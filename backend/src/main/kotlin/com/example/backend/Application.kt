package com.example.backend

import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.http.*
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.serialization.json.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mindrot.jbcrypt.BCrypt
import java.sql.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.Date

private lateinit var db: HikariDataSource
private val apiJson = Json { ignoreUnknownKeys = true }
private class ApiError(val status: HttpStatusCode, message: String): RuntimeException(message)
private fun bad(message: String): Nothing = throw ApiError(HttpStatusCode.BadRequest, message)
private fun missing(): Nothing = throw ApiError(HttpStatusCode.NotFound, "Not found")
private fun unauthorized(): Nothing = throw ApiError(HttpStatusCode.Unauthorized, "Unauthorized")
private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
private fun token() = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
private fun JsonObject.str(k: String): String? = this[k]?.jsonPrimitive?.contentOrNull
private fun JsonObject.req(k: String) = str(k)?.trim()?.takeIf { it.isNotEmpty() } ?: bad("Missing $k")
private fun JsonObject.num(k: String) = str(k)?.toLongOrNull() ?: bad("Invalid $k")
private fun JsonObject.coord(k: String, limit: Double): Double? = str(k)?.let { it.toDoubleOrNull()?.takeIf { n -> n.isFinite() && n in -limit..limit } ?: bad("Invalid $k") }
private fun JsonObject.choice(k: String, default: String, vararg allowed: String) = (str(k) ?: default).also { if (it !in allowed) bad("Invalid $k") }
private fun password(p: String) = p.also { if (it.length < 8 || it.toByteArray().size > 72) bad("Password must be 8+ characters and at most 72 bytes") }
private fun email(s: String) = s.trim().lowercase().also { if (it.length > 255 || !it.matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) bad("Invalid email") }
private fun PreparedStatement.bind(args: Array<out Any?>) { args.forEachIndexed { i, v -> setObject(i + 1, v) } }
private fun Connection.exec(sql: String, vararg args: Any?): Int = prepareStatement(sql).use { it.bind(args); it.executeUpdate() }
private fun Connection.insert(sql: String, vararg args: Any?): Long = prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { it.bind(args); it.executeUpdate(); it.generatedKeys.use { r -> r.next(); r.getLong(1) } }
private fun Connection.rows(sql: String, vararg args: Any?): List<JsonObject> = prepareStatement(sql).use { s -> s.bind(args); s.executeQuery().use { r -> buildList { while (r.next()) add(buildJsonObject { for (i in 1..r.metaData.columnCount) { val v = r.getObject(i); put(r.metaData.getColumnLabel(i), when(v) { null -> JsonNull; is Number -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> JsonPrimitive(v.toString()) }) } }) } } }
private suspend fun <T> sql(block: (Connection) -> T): T = withContext(Dispatchers.IO) { db.connection.use(block) }
private suspend fun <T> tx(block: (Connection) -> T): T = sql { c -> c.autoCommit = false; try { block(c).also { c.commit() } } catch(e: Throwable) { c.rollback(); throw e } }
private suspend fun ApplicationCall.body() = receive<JsonObject>()
private fun ApplicationCall.uid() = principal<JWTPrincipal>()?.payload?.subject?.toLongOrNull() ?: unauthorized()
private fun ApplicationCall.sid() = principal<JWTPrincipal>()?.payload?.id ?: unauthorized()
private fun ApplicationCall.id(key: String = "id") = parameters[key]?.toLongOrNull()?.takeIf { it > 0 } ?: bad("Invalid $key")
private suspend fun ApplicationCall.ok(message: String = "OK") = respond(buildJsonObject { put("success", true); put("message", message) })
private suspend fun ApplicationCall.created(id: Long) = respond(HttpStatusCode.Created, buildJsonObject { put("success", true); put("id", id) })
private fun Int.changed() { if (this == 0) missing() }
private fun Connection.own(table: String, id: Long, uid: Long) { if (rows("SELECT id FROM $table WHERE id=? AND user_id=?", id, uid).isEmpty()) missing() }

private fun sendResetEmail(email: String, reset: String) {
    val host = System.getenv("SOS_SMTP_HOST") ?: error("Missing SMTP host")
    val user = System.getenv("SOS_SMTP_USER") ?: error("Missing SMTP user")
    val pass = System.getenv("SOS_SMTP_PASSWORD") ?: error("Missing SMTP password")
    val props = java.util.Properties().apply {
        put("mail.smtp.host", host); put("mail.smtp.port", System.getenv("SOS_SMTP_PORT") ?: "587")
        put("mail.smtp.auth", "true"); put("mail.smtp.starttls.enable", "true"); put("mail.smtp.starttls.required", "true")
        put("mail.smtp.connectiontimeout", "10000"); put("mail.smtp.timeout", "10000")
    }
    val session = jakarta.mail.Session.getInstance(props, object : jakarta.mail.Authenticator() {
        override fun getPasswordAuthentication() = jakarta.mail.PasswordAuthentication(user, pass)
    })
    val msg = jakarta.mail.internet.MimeMessage(session)
    msg.setFrom(jakarta.mail.internet.InternetAddress(user))
    msg.setRecipients(jakarta.mail.Message.RecipientType.TO, email)
    msg.subject = "SOS SAFE password reset"
    msg.setText("Your reset token: $reset. Expires in 15 minutes.")
    jakarta.mail.Transport.send(msg)
}

fun main() {
    val secret = System.getenv("SOS_JWT_SECRET") ?: error("Missing SOS_JWT_SECRET")
    require(secret.length >= 32)
    val algorithm = Algorithm.HMAC256(secret)
    db = HikariDataSource(HikariConfig().apply {
        jdbcUrl = "jdbc:mysql://localhost:3306/sos_safe"
        username = "sos_app"
        password = System.getenv("SOS_DB_PASSWORD") ?: error("Missing SOS_DB_PASSWORD")
        driverClassName = "com.mysql.cj.jdbc.Driver"
        maximumPoolSize = 5
    })
    embeddedServer(Netty, port=8080, host=System.getenv("SOS_HOST") ?: "127.0.0.1") {
        install(ContentNegotiation) { json(apiJson) }
        install(StatusPages) {
            exception<ApiError> { call, e -> call.respond(e.status, buildJsonObject { put("success", false); put("message", e.message ?: "Error") }) }
            exception<SQLException> { call, e -> call.respond(if (e.errorCode == 1062) HttpStatusCode.Conflict else HttpStatusCode.InternalServerError, buildJsonObject { put("success", false); put("message", if (e.errorCode == 1062) "Duplicate data" else "Database error") }) }
            exception<io.ktor.server.plugins.BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, buildJsonObject { put("message", "Invalid request") }) }
            exception<IllegalArgumentException> { call, _ -> call.respond(HttpStatusCode.BadRequest, buildJsonObject { put("message", "Invalid request") }) }
        }
        install(Authentication) {
            jwt("auth-jwt") {
                verifier(JWT.require(algorithm).withIssuer("sos-safe").build())
                validate { credential ->
                    val uid = credential.payload.subject?.toLongOrNull()
                    val sid = credential.payload.id
                    if (uid != null && sid != null && sql { it.rows("SELECT s.id FROM user_sessions s JOIN users u ON u.id=s.user_id WHERE s.user_id=? AND s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>NOW() AND u.is_active=TRUE", uid, hash(sid)).isNotEmpty() }) JWTPrincipal(credential.payload) else null
                }
            }
        }
        routing {
            get("/") { call.respondText("SOS SAFE Backend is running") }
            get("/api/health") { val ok = runCatching { sql { it.isValid(5) } }.getOrDefault(false); call.respondText(if(ok) "Backend OK - MySQL Connected" else "MySQL Connection Failed", status=if(ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable) }
            post("/api/auth/register") {
                val b=call.body(); val name=b.req("fullName"); if(name.length>100) bad("Name too long")
                val e=email(b.req("email")); val p=password(b.str("password") ?: bad("Missing password"))
                sql { it.insert("INSERT INTO users(full_name,email,password_hash) VALUES(?,?,?)",name,e,BCrypt.hashpw(p,BCrypt.gensalt(12))) }
                call.respond(HttpStatusCode.Created, buildJsonObject { put("success",true); put("message","Dang ky thanh cong") })
            }
            post("/api/auth/login") {
                val b=call.body(); val e=email(b.req("email")); val p=b.str("password") ?: bad("Missing password")
                val uid=sql { c -> val u=c.rows("SELECT id,password_hash FROM users WHERE email=? AND is_active=TRUE",e).firstOrNull() ?: unauthorized(); val h=u.str("password_hash") ?: unauthorized(); if(p.toByteArray().size>72 || !BCrypt.checkpw(p,h)) unauthorized(); u.num("id") }
                val sid=token(); val expiry=Date(System.currentTimeMillis()+3600000)
                sql { it.insert("INSERT INTO user_sessions(user_id,token_hash,expires_at) VALUES(?,?,?)",uid,hash(sid),Timestamp(expiry.time)) }
                val jwt=JWT.create().withIssuer("sos-safe").withSubject(uid.toString()).withJWTId(sid).withExpiresAt(expiry).sign(algorithm)
                call.respond(buildJsonObject { put("success",true); put("message","Dang nhap thanh cong"); put("token",jwt) })
            }
            post("/api/auth/forgot-password") {
                val e=email(call.body().req("email")); val reset=token()
                val found=tx { c -> val u=c.rows("SELECT id FROM users WHERE email=? AND is_active=TRUE",e).firstOrNull(); if(u==null) false else { val id=u.num("id"); c.exec("UPDATE password_reset_tokens SET used_at=NOW() WHERE user_id=? AND used_at IS NULL",id); c.insert("INSERT INTO password_reset_tokens(user_id,token_hash,expires_at) VALUES(?,?,DATE_ADD(NOW(),INTERVAL 15 MINUTE))",id,hash(reset)); true } }
                // Local development only: explicitly opt in to console delivery. Never expose reset token in HTTP response.
                if(found) {
                    if(System.getenv("SOS_DEV_RESET") == "true") println("LOCAL RESET TOKEN: $reset")
                    else withContext(Dispatchers.IO) { runCatching { sendResetEmail(e, reset) }.onFailure { System.err.println("Reset email delivery failed") } }
                }
                call.ok("If the account exists, a reset request was created")
            }
            post("/api/auth/reset-password") {
                val b=call.body(); val h=hash(b.req("token")); val p=password(b.str("password") ?: bad("Missing password"))
                tx { c -> val r=c.rows("SELECT id,user_id FROM password_reset_tokens WHERE token_hash=? AND used_at IS NULL AND expires_at>NOW() FOR UPDATE",h).firstOrNull() ?: bad("Invalid or expired reset token"); val uid=r.num("user_id"); c.exec("UPDATE users SET password_hash=? WHERE id=?",BCrypt.hashpw(p,BCrypt.gensalt(12)),uid); c.exec("UPDATE password_reset_tokens SET used_at=NOW() WHERE user_id=? AND used_at IS NULL",uid); c.exec("UPDATE user_sessions SET revoked_at=NOW() WHERE user_id=? AND revoked_at IS NULL",uid) }
                call.ok("Password reset successful")
            }
            authenticate("auth-jwt") {
                get("/api/auth/verify") { call.ok("Token hop le - User ID: ${call.uid()}") }
                post("/api/auth/logout") { sql { it.exec("UPDATE user_sessions SET revoked_at=NOW() WHERE user_id=? AND token_hash=?",call.uid(),hash(call.sid())) }; call.ok() }
                get("/api/users/profile") { call.respond(sql { it.rows("SELECT id,full_name,email,phone,avatar_url,location_sharing FROM users WHERE id=?",call.uid()).firstOrNull() ?: missing() }) }
                put("/api/users/profile") { val b=call.body(); sql { it.exec("UPDATE users SET full_name=COALESCE(?,full_name),phone=COALESCE(?,phone),avatar_url=COALESCE(?,avatar_url),location_sharing=COALESCE(?,location_sharing) WHERE id=?",b.str("fullName"),b.str("phone"),b.str("avatarUrl"),b.str("locationSharing")?.toBooleanStrictOrNull(),call.uid()) }; call.ok() }
                route("/api/contacts") {
                    get { call.respond(sql { it.rows("SELECT * FROM emergency_contacts WHERE user_id=? ORDER BY priority,id",call.uid()) }) }
                    post { val b=call.body(); call.created(sql { it.insert("INSERT INTO emergency_contacts(user_id,full_name,phone,email,relationship,priority) VALUES(?,?,?,?,?,?)",call.uid(),b.req("fullName"),b.req("phone"),b.str("email"),b.str("relationship"),b.str("priority")?.toIntOrNull() ?: 1) }) }
                    put("/{id}") { val b=call.body(); sql { c -> c.own("emergency_contacts",call.id(),call.uid()); c.exec("UPDATE emergency_contacts SET full_name=COALESCE(?,full_name),phone=COALESCE(?,phone),email=COALESCE(?,email),relationship=COALESCE(?,relationship),priority=COALESCE(?,priority) WHERE id=? AND user_id=?",b.str("fullName"),b.str("phone"),b.str("email"),b.str("relationship"),b.str("priority")?.toIntOrNull(),call.id(),call.uid()) }; call.ok() }
                    put("/{id}/priority") {

                        val uid = call.uid()
                        val id = call.id()

                        tx { c ->

                            c.own("emergency_contacts", id, uid)

                            val contacts = c.rows(
                                """
            SELECT id
            FROM emergency_contacts
            WHERE user_id = ?
            ORDER BY priority, id
            FOR UPDATE
            """.trimIndent(),
                                uid
                            )

                            val orderedIds = listOf(id) +
                                    contacts.map { it.num("id") }
                                        .filter { it != id }

                            orderedIds.forEachIndexed { index, contactId ->

                                c.exec(
                                    """
                UPDATE emergency_contacts
                SET priority = ?
                WHERE id = ? AND user_id = ?
                """.trimIndent(),
                                    index + 1,
                                    contactId,
                                    uid
                                )
                            }
                        }

                        call.ok()
                    }
                    put("/{id}/link") {
                        val uid=call.uid(); val id=call.id(); val e=email(call.body().req("email"))
                        tx { c ->
                            val contact=c.rows("SELECT email FROM emergency_contacts WHERE id=? AND user_id=?",id,uid).firstOrNull() ?: missing()
                            if(contact.str("email")?.lowercase()!=e) bad("Contact email must match")
                            val target=c.rows("SELECT id FROM users WHERE email=? AND is_active=TRUE AND id<>?",e,uid).firstOrNull() ?: missing()
                            c.exec("UPDATE emergency_contacts SET linked_user_id=? WHERE id=? AND user_id=?",target.num("id"),id,uid)
                        }; call.ok()
                    }
                    delete("/{id}/link") { sql { c -> c.own("emergency_contacts",call.id(),call.uid()); c.exec("UPDATE emergency_contacts SET linked_user_id=NULL WHERE id=? AND user_id=?",call.id(),call.uid()) }; call.ok() }
                    delete("/{id}") { sql { it.exec("DELETE FROM emergency_contacts WHERE id=? AND user_id=?",call.id(),call.uid()).changed() }; call.ok() }
                }
                route("/api/circles") {
                    get { call.respond(sql { it.rows("SELECT * FROM safety_circles WHERE user_id=?",call.uid()) }) }
                    post { val b=call.body(); call.created(sql { it.insert("INSERT INTO safety_circles(user_id,name,description) VALUES(?,?,?)",call.uid(),b.req("name"),b.str("description")) }) }
                    put("/{id}") { val b=call.body(); sql { c -> c.own("safety_circles",call.id(),call.uid()); c.exec("UPDATE safety_circles SET name=COALESCE(?,name),description=COALESCE(?,description) WHERE id=? AND user_id=?",b.str("name"),b.str("description"),call.id(),call.uid()) }; call.ok() }
                    delete("/{id}") { sql { it.exec("DELETE FROM safety_circles WHERE id=? AND user_id=?",call.id(),call.uid()).changed() }; call.ok() }
                    get("/{id}/members") { call.respond(sql { c -> c.own("safety_circles",call.id(),call.uid()); c.rows("SELECT m.*,c.full_name,c.phone FROM safety_circle_members m JOIN emergency_contacts c ON c.id=m.contact_id AND c.user_id=m.user_id WHERE m.circle_id=? AND m.user_id=? ORDER BY m.priority",call.id(),call.uid()) }) }
                    post("/{id}/members") { val b=call.body(); call.created(tx { c -> val uid=call.uid(); val id=call.id(); val contact=b.num("contactId"); c.own("safety_circles",id,uid); c.own("emergency_contacts",contact,uid); c.insert("INSERT INTO safety_circle_members(user_id,circle_id,contact_id,priority) VALUES(?,?,?,?)",uid,id,contact,b.str("priority")?.toIntOrNull() ?: 1) }) }
                    put("/{id}/members/{contactId}") { val b=call.body(); sql { it.exec("UPDATE safety_circle_members SET priority=? WHERE circle_id=? AND contact_id=? AND user_id=?",b.num("priority"),call.id(),call.id("contactId"),call.uid()) }; call.ok() }
                    delete("/{id}/members/{contactId}") { sql { it.exec("DELETE FROM safety_circle_members WHERE circle_id=? AND contact_id=? AND user_id=?",call.id(),call.id("contactId"),call.uid()).changed() }; call.ok() }
                }
                route("/api/sos") {
                    get { call.respond(sql { it.rows("SELECT * FROM sos_events WHERE user_id=? ORDER BY started_at DESC",call.uid()) }) }
                    get("/received") { call.respond(sql { it.rows("SELECT e.*,r.id AS recipient_id,r.status AS delivery_status FROM sos_recipients r JOIN sos_events e ON e.id=r.sos_event_id WHERE r.recipient_user_id=? ORDER BY e.started_at DESC",call.uid()) }) }
                    post { val b=call.body(); val uid=call.uid(); val type=b.choice("emergencyType","OTHER","FIRE","CRIME","ACCIDENT","MEDICAL","NATURAL_DISASTER","OTHER"); val trigger=b.choice("triggerType","BUTTON","BUTTON","SHAKE","POWER_BUTTON","DURESS_PIN"); val lat=b.coord("latitude",90.0); val lon=b.coord("longitude",180.0); if((lat==null)!=(lon==null)) bad("Both coordinates required")
                        call.created(tx { c -> val id=c.insert("INSERT INTO sos_events(event_uuid,user_id,emergency_type,trigger_type,latitude,longitude,address,message,is_test) VALUES(?,?,?,?,?,?,?,?,?)",UUID.randomUUID().toString(),uid,type,trigger,lat,lon,b.str("address"),b.str("message"),b.str("isTest")?.toBooleanStrictOrNull() ?: false); c.exec("INSERT INTO sos_recipients(sos_event_id,user_id,contact_id,recipient_user_id,delivery_method,status) SELECT ?,user_id,id,linked_user_id,IF(linked_user_id IS NULL,'SMS','PUSH'),'PENDING' FROM emergency_contacts WHERE user_id=?",id,uid); id })
                    }
                    get("/{id}") { call.respond(sql { it.rows("SELECT * FROM sos_events WHERE id=? AND (user_id=? OR EXISTS(SELECT 1 FROM sos_recipients r WHERE r.sos_event_id=sos_events.id AND r.recipient_user_id=?))",call.id(),call.uid(),call.uid()).firstOrNull() ?: missing() }) }
                    put("/{id}/status") { val b=call.body(); val status=b.choice("status","","CANCELLED","RESOLVED"); sql { it.exec("UPDATE sos_events SET status=?,ended_at=NOW() WHERE id=? AND user_id=? AND status='ACTIVE'",status,call.id(),call.uid()).changed() }; call.ok() }
                    put("/{id}/audio") { val b=call.body(); sql { c -> c.own("sos_events",call.id(),call.uid()); c.exec("UPDATE sos_events SET audio_url=? WHERE id=? AND user_id=?",b.req("audioUrl"),call.id(),call.uid()) }; call.ok() }
                    get("/{id}/recipients") { call.respond(sql { c -> c.own("sos_events",call.id(),call.uid()); c.rows("SELECT * FROM sos_recipients WHERE sos_event_id=? AND user_id=?",call.id(),call.uid()) }) }
                    post("/{id}/acknowledge") { sql { it.exec("UPDATE sos_recipients SET status='ACKNOWLEDGED',acknowledged_at=NOW() WHERE sos_event_id=? AND recipient_user_id=?",call.id(),call.uid()).changed() }; call.ok() }
                    get("/{id}/locations") { call.respond(sql { c -> val id=call.id(); val uid=call.uid(); if(c.rows("SELECT id FROM sos_events WHERE id=? AND (user_id=? OR EXISTS(SELECT 1 FROM sos_recipients r WHERE r.sos_event_id=sos_events.id AND r.recipient_user_id=?))",id,uid,uid).isEmpty()) missing(); c.rows("SELECT * FROM sos_locations WHERE sos_event_id=? ORDER BY recorded_at",id) }) }
                }
                route("/api/locations") {
                    get { call.respond(sql { it.rows("SELECT * FROM sos_locations WHERE user_id=? ORDER BY recorded_at DESC LIMIT 100",call.uid()) }) }
                    post { val b=call.body(); val uid=call.uid(); val lat=b.coord("latitude",90.0) ?: bad("Missing latitude"); val lon=b.coord("longitude",180.0) ?: bad("Missing longitude"); val event=b.str("sosEventId")?.let { it.toLongOrNull() ?: bad("Invalid sosEventId") }; call.created(tx { c -> if(event!=null) c.own("sos_events",event,uid); c.insert("INSERT INTO sos_locations(user_id,sos_event_id,latitude,longitude,accuracy,battery_level,address) VALUES(?,?,?,?,?,?,?)",uid,event,lat,lon,b.str("accuracy")?.toDoubleOrNull(),b.str("batteryLevel")?.toIntOrNull(),b.str("address")) }) }
                }
            }
        }
    }.start(wait=true)
}

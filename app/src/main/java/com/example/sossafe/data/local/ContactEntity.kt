package com.example.sossafe.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.sossafe.Contact
import java.util.UUID

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String,
    val email: String = "",
    val relation: String = "",
    val priority: Int,

    val userId: Long? = null,
    val serverId: Long? = null,
    val linkedUserId: Long? = null,
)

fun ContactEntity.toModel() = Contact(
    name = name,
    phone = phone,
    priority = priority,
    email = email,
    relation = relation,
    id = id,
)

fun Contact.toEntity(
    userId: Long? = null,
    serverId: Long? = null,
    linkedUserId: Long? = null,
) = ContactEntity(
    id = id,
    name = name,
    phone = phone,
    email = email,
    relation = relation,
    priority = priority,
    userId = userId,
    serverId = serverId,
    linkedUserId = linkedUserId,
)
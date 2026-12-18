package com.example.sossafe.data.repository

import com.example.sossafe.Contact
import com.example.sossafe.data.local.ContactDao
import com.example.sossafe.data.local.toEntity
import com.example.sossafe.data.local.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.example.sossafe.data.local.ContactEntity
import com.example.sossafe.data.remote.ContactApiService
import java.util.UUID
import com.example.sossafe.data.remote.SaveContactRequestDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ContactRepository(
    private val dao: ContactDao
) {

    fun observeContacts(
        userId: Long
    ): Flow<List<Contact>> =
        dao.observeAll(userId).map { list ->
            list.map { it.toModel() }
        }

    suspend fun add(
        contact: Contact,
        userId: Long,
        makeDefault: Boolean
    ) {
        dao.addContact(
            contact = contact.toEntity(userId = userId),
            userId = userId,
            makeDefault = makeDefault
        )
    }

    suspend fun delete(
        id: String,
        userId: Long
    ): Boolean {
        return dao.deleteById(id, userId) > 0
    }

    suspend fun update(
        contact: Contact,
        userId: Long
    ): Boolean {
        return dao.updateContact(
            id = contact.id,
            userId = userId,
            name = contact.name,
            phone = contact.phone,
            email = contact.email,
            relation = contact.relation
        ) > 0
    }

    suspend fun makeDefault(
        id: String,
        userId: Long
    ) {
        dao.makeDefault(id, userId)
    }
    suspend fun syncFromServer(
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) {
        val response = api.getContacts(
            authorization = "Bearer $accessToken"
        )

        check(response.isSuccessful) {
            "Không thể tải liên hệ: ${response.code()}"
        }

        val serverContacts = requireNotNull(
            response.body()
        )

        check(serverContacts.all {
            it.userId == userId
        }) {
            "Dữ liệu không thuộc tài khoản hiện tại"
        }

        val entities = serverContacts.map { item ->
            ContactEntity(
                id = UUID.randomUUID().toString(),
                name = item.fullName,
                phone = item.phone,
                email = item.email.orEmpty(),
                relation = item.relationship.orEmpty(),
                priority = item.priority,
                userId = userId,
                serverId = item.id,
                linkedUserId = item.linkedUserId
            )
        }

        dao.mergeServerContacts(
            userId = userId,
            contacts = entities
        )
    }
    private val uploadMutex = Mutex()
    suspend fun uploadContact(
        localId: String,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) = uploadMutex.withLock {

        val contact = dao.getContact(
            localId,
            userId
        ) ?: error("Không tìm thấy liên hệ")

        if (contact.serverId != null) {
            return@withLock
        }

        val response = api.createContact(
            authorization = "Bearer $accessToken",
            body = SaveContactRequestDto(
                fullName = contact.name,
                phone = contact.phone,
                email = contact.email.ifBlank { null },
                relationship = contact.relation.ifBlank { null },
                priority = contact.priority
            )
        )

        check(response.isSuccessful) {
            "Không thể tải liên hệ: ${response.code()}"
        }

        val result = requireNotNull(response.body())

        check(result.success) {
            "Backend không thể tạo liên hệ"
        }

        check(
            dao.updateServerId(
                localId = contact.id,
                userId = userId,
                serverId = result.id
            ) == 1
        ) {
            "Không thể lưu serverId"
        }
    }
    suspend fun updateContactWithServer(
        contact: Contact,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) = uploadMutex.withLock {

        val existing = dao.getContact(
            contact.id,
            userId
        ) ?: error("Không tìm thấy liên hệ")

        val serverId = existing.serverId

        if (serverId != null) {

            val response = api.updateContact(
                authorization = "Bearer $accessToken",
                id = serverId,
                body = SaveContactRequestDto(
                    fullName = contact.name,
                    phone = contact.phone,
                    email = contact.email,
                    relationship = contact.relation,
                    priority = existing.priority
                )
            )

            check(response.isSuccessful) {
                "Không thể cập nhật máy chủ: ${response.code()}"
            }
        }

        check(
            dao.updateContact(
                id = contact.id,
                userId = userId,
                name = contact.name,
                phone = contact.phone,
                email = contact.email,
                relation = contact.relation
            ) == 1
        ) {
            "Không thể cập nhật Room"
        }
    }
    suspend fun deleteContactWithServer(
        localId: String,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) = uploadMutex.withLock {

        val existing = dao.getContact(
            localId,
            userId
        ) ?: error("Không tìm thấy liên hệ")

        val serverId = existing.serverId

        if (serverId != null) {

            val response = api.deleteContact(
                authorization = "Bearer $accessToken",
                id = serverId
            )

            check(
                response.isSuccessful ||
                        response.code() == 404
            ) {
                "Không thể xóa trên máy chủ: ${response.code()}"
            }
        }

        check(
            dao.deleteById(
                id = localId,
                userId = userId
            ) == 1
        ) {
            "Không thể xóa trong Room"
        }
    }
    suspend fun makeDefaultWithServer(
        localId: String,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) = uploadMutex.withLock {

        val contact = dao.getContact(
            localId,
            userId
        ) ?: error("Không tìm thấy liên hệ")

        val serverId = contact.serverId
            ?: error("Liên hệ chưa đồng bộ máy chủ")

        val response = api.makeDefaultContact(
            authorization = "Bearer $accessToken",
            id = serverId
        )

        check(response.isSuccessful) {
            "Không thể thay đổi mức ưu tiên"
        }

        syncFromServer(
            userId = userId,
            accessToken = accessToken,
            api = api
        )
    }
}
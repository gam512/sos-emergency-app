package com.example.sossafe.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ContactDao {

    @Query("""
    SELECT * FROM contacts
    WHERE userId = :userId
    AND serverId = :serverId
    LIMIT 1
""")
    abstract suspend fun findByServerId(
        userId: Long,
        serverId: Long
    ): ContactEntity?

    @androidx.room.Update
    abstract suspend fun updateEntity(
        contact: ContactEntity
    ): Int

    @Query("""
    SELECT * FROM contacts
    WHERE userId = :userId
    AND serverId IS NULL
""")
    abstract suspend fun getUnsyncedContacts(
        userId: Long
    ): List<ContactEntity>

    @Transaction
    open suspend fun mergeServerContacts(
        userId: Long,
        contacts: List<ContactEntity>
    ) {
        require(contacts.all {
            it.userId == userId && it.serverId != null
        })

        contacts.forEach { contact ->
            val existing = findByServerId(
                userId,
                requireNotNull(contact.serverId)
            )

            if (existing == null) {
                insert(contact)
            } else {
                updateEntity(
                    contact.copy(id = existing.id)
                )
            }
        }
    }

    @Query("""
        SELECT * FROM contacts
        WHERE userId = :userId
        ORDER BY priority ASC, id ASC
    """)
    abstract fun observeAll(
        userId: Long
    ): Flow<List<ContactEntity>>

    @Insert
    abstract suspend fun insert(
        contact: ContactEntity
    ): Long

    @Query("""
        UPDATE contacts
        SET priority = priority + 1
        WHERE userId = :userId
    """)
    abstract suspend fun bumpAllPriorities(
        userId: Long
    )

    @Query("""
        SELECT COALESCE(MAX(priority), 0)
        FROM contacts
        WHERE userId = :userId
    """)
    abstract suspend fun maxPriority(
        userId: Long
    ): Int

    @Query("""
        DELETE FROM contacts
        WHERE id = :id AND userId = :userId
    """)
    abstract suspend fun deleteById(
        id: String,
        userId: Long
    ): Int

    @Query("""
        UPDATE contacts
        SET name = :name,
            phone = :phone,
            email = :email,
            relation = :relation
        WHERE id = :id AND userId = :userId
    """)
    abstract suspend fun updateContact(
        id: String,
        userId: Long,
        name: String,
        phone: String,
        email: String,
        relation: String
    ): Int

    @Query("""
        UPDATE contacts
        SET priority = 1
        WHERE id = :id AND userId = :userId
    """)
    abstract suspend fun setPriorityFirst(
        id: String,
        userId: Long
    ): Int

    @Query("""
        SELECT * FROM contacts
        WHERE id = :id AND userId = :userId
        LIMIT 1
    """)
    abstract suspend fun getContact(
        id: String,
        userId: Long
    ): ContactEntity?

    @Transaction
    open suspend fun makeDefault(
        id: String,
        userId: Long
    ) {
        val contact = getContact(id, userId)
            ?: return

        if (contact.priority == 1) return

        bumpAllPriorities(userId)
        setPriorityFirst(id, userId)
    }

    @Transaction
    open suspend fun addContact(
        contact: ContactEntity,
        userId: Long,
        makeDefault: Boolean
    ) {
        val ownedContact = contact.copy(
            userId = userId
        )

        if (makeDefault) {
            bumpAllPriorities(userId)

            insert(
                ownedContact.copy(priority = 1)
            )
        } else {
            insert(
                ownedContact.copy(
                    priority = maxPriority(userId) + 1
                )
            )
        }
    }
    @Query("""
    UPDATE contacts
    SET serverId = :serverId
    WHERE id = :localId
    AND userId = :userId
    AND serverId IS NULL
""")
    abstract suspend fun updateServerId(
        localId: String,
        userId: Long,
        serverId: Long
    ): Int

    @Query("""
    SELECT * FROM contacts
    WHERE userId = :userId
    ORDER BY priority ASC, id ASC
""")
    abstract suspend fun getAllContacts(
        userId: Long
    ): List<ContactEntity>
}
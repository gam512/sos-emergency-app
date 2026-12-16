package com.example.sossafe.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ContactDao {

    /** Tự phát lại danh sách mỗi khi bảng thay đổi. */
    @Query("SELECT * FROM contacts ORDER BY priority ASC, id ASC")
    abstract fun observeAll(): Flow<List<ContactEntity>>

    @Insert
    abstract suspend fun insert(contact: ContactEntity): Long

    @Query("UPDATE contacts SET priority = priority + 1")
    abstract suspend fun bumpAllPriorities()

    @Query("SELECT COALESCE(MAX(priority), 0) FROM contacts")
    abstract suspend fun maxPriority(): Int

    @Query("DELETE FROM contacts WHERE id = :id")
    abstract suspend fun deleteById(id: Long)

    /**
     * Thêm liên hệ. Nếu đặt làm mặc định thì lên ưu tiên 1 và đẩy các liên hệ cũ xuống một bậc,
     * ngược lại xếp cuối danh sách. Chạy trong một transaction nên không bao giờ bị dở dang.
     */
    @Transaction
    open suspend fun addContact(contact: ContactEntity, makeDefault: Boolean) {
        if (makeDefault) {
            bumpAllPriorities()
            insert(contact.copy(priority = 1))
        } else {
            insert(contact.copy(priority = maxPriority() + 1))
        }
    }
}

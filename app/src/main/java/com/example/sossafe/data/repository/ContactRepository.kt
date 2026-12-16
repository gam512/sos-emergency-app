package com.example.sossafe.data.repository

import com.example.sossafe.Contact
import com.example.sossafe.data.local.ContactDao
import com.example.sossafe.data.local.toEntity
import com.example.sossafe.data.local.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Nơi duy nhất màn hình/ViewModel lấy dữ liệu liên hệ.
 * Sau này sẽ thêm Retrofit vào đây (gọi API rồi ghi vào Room), giao diện không phải sửa.
 */
class ContactRepository(private val dao: ContactDao) {

    val contacts: Flow<List<Contact>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun add(contact: Contact, makeDefault: Boolean) {
        dao.addContact(contact.toEntity(), makeDefault)
    }

    suspend fun delete(id: Long) {
        dao.deleteById(id)
    }
}

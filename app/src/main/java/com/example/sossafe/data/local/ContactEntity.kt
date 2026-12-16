package com.example.sossafe.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.sossafe.Contact

/** Một dòng trong bảng "contacts" của Room (lưu trên máy). */
@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val email: String = "",
    val relation: String = "",
    val priority: Int,
)

fun ContactEntity.toModel() = Contact(
    name = name,
    phone = phone,
    priority = priority,
    email = email,
    relation = relation,
    id = id,
)

fun Contact.toEntity() = ContactEntity(
    id = id,
    name = name,
    phone = phone,
    email = email,
    relation = relation,
    priority = priority,
)

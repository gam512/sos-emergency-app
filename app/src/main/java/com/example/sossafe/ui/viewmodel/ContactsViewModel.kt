package com.example.sossafe.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sossafe.Contact
import com.example.sossafe.data.local.AppDatabase
import com.example.sossafe.data.repository.ContactRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ContactsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ContactRepository(AppDatabase.get(application).contactDao())

    val contacts: StateFlow<List<Contact>> = repository.contacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addContact(contact: Contact, makeDefault: Boolean) {
        viewModelScope.launch { repository.add(contact, makeDefault) }
    }

    fun deleteContact(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }
}

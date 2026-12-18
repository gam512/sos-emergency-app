package com.example.sossafe.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sossafe.Contact
import com.example.sossafe.data.local.AppDatabase
import com.example.sossafe.data.repository.ContactRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import com.example.sossafe.data.remote.ContactApiService

@OptIn(ExperimentalCoroutinesApi::class)
class ContactsViewModel(application: Application) :
    AndroidViewModel(application) {

    private val repository = ContactRepository(
        AppDatabase.get(application).contactDao()
    )

    private val currentUserId =
        MutableStateFlow<Long?>(null)

    private val _contacts =
        MutableStateFlow<List<Contact>>(emptyList())

    val contacts: StateFlow<List<Contact>> =
        _contacts.asStateFlow()

    private val _error =
        MutableStateFlow<String?>(null)

    val error: StateFlow<String?> =
        _error.asStateFlow()
    private val _isSyncing = MutableStateFlow(false)

    val isSyncing: StateFlow<Boolean> =
        _isSyncing.asStateFlow()

    init {
        viewModelScope.launch {
            currentUserId.flatMapLatest { userId ->
                if (userId == null) {
                    flowOf(emptyList<Contact>())
                } else {
                    repository.observeContacts(userId)
                }.map { userId to it }
            }.collect { (userId, items) ->
                if (currentUserId.value == userId) {
                    _contacts.value = items
                }
            }
        }
    }

    fun setUserId(userId: Long?) {
        if (currentUserId.value == userId) return

        _contacts.value = emptyList()
        _error.value = null
        currentUserId.value = userId
    }

    private fun execute(
        action: suspend (Long) -> Unit
    ) {
        val userId = currentUserId.value

        if (userId == null) {
            _error.value = "Chưa xác định tài khoản"
            return
        }

        viewModelScope.launch {
            if (currentUserId.value != userId) {
                return@launch
            }

            _error.value = null

            try {
                action(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentUserId.value == userId) {
                    _error.value = "Không thể lưu thay đổi liên hệ"
                }
            }
        }
    }

    suspend fun addContact(
        contact: Contact,
        makeDefault: Boolean,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ): String? {

        if (currentUserId.value != userId) {
            return "Phiên đăng nhập không hợp lệ"
        }

        _error.value = null

        var savedLocally = false

        return try {

            repository.add(
                contact = contact,
                userId = userId,
                makeDefault = makeDefault
            )

            savedLocally = true

            repository.uploadContact(
                localId = contact.id,
                userId = userId,
                accessToken = accessToken,
                api = api
            )

            null

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {

            val message = if (savedLocally) {
                "Đã lưu trên thiết bị nhưng chưa đồng bộ máy chủ"
            } else {
                "Không thể lưu liên hệ"
            }

            if (currentUserId.value == userId) {
                _error.value = message
            }

            message
        }
    }

    suspend fun updateContact(
        contact: Contact,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ): String? {

        if (currentUserId.value != userId) {
            return "Phiên đăng nhập không hợp lệ"
        }

        return try {

            repository.updateContactWithServer(
                contact = contact,
                userId = userId,
                accessToken = accessToken,
                api = api
            )

            null

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Không thể cập nhật liên hệ"
        }
    }

    suspend fun deleteContact(
        id: String,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ): String? {

        if (currentUserId.value != userId) {
            return "Phiên đăng nhập không hợp lệ"
        }

        return try {

            repository.deleteContactWithServer(
                localId = id,
                userId = userId,
                accessToken = accessToken,
                api = api
            )

            null

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Không thể xóa liên hệ"
        }
    }

    suspend fun makeDefault(
        id: String,
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ): String? {

        if (currentUserId.value != userId) {
            return "Phiên đăng nhập không hợp lệ"
        }

        return try {

            repository.makeDefaultWithServer(
                localId = id,
                userId = userId,
                accessToken = accessToken,
                api = api
            )

            null

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Không thể đặt ưu tiên. Hãy kiểm tra kết nối và trạng thái đồng bộ."
        }
    }

    fun clearError() {
        _error.value = null
    }
    suspend fun syncContacts(
        userId: Long,
        accessToken: String,
        api: ContactApiService
    ) {
        if (currentUserId.value != userId) return

        _isSyncing.value = true
        _error.value = null

        try {
            repository.syncFromServer(
                userId = userId,
                accessToken = accessToken,
                api = api
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (currentUserId.value == userId) {
                _error.value =
                    "Không thể đồng bộ liên hệ từ máy chủ"
            }
        } finally {
            _isSyncing.value = false
        }
    }
}
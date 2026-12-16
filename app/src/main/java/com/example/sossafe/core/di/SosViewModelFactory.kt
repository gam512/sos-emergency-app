package com.example.sossafe.core.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.sossafe.SosApplication

/**
 * Factory dựng ViewModel dùng [AppContainer] mà không cần Hilt/Koin.
 *
 * ### Quy tắc chọn scope ViewModel trong NavHost Compose
 * 1. **Activity scope** (`viewModel(viewModelStoreOwner = activity, factory = ...)`):
 *    Dùng cho `SosViewModel` vì phiên SOS cần sống xuyên suốt chuỗi màn hình
 *    `Home -> EmergencyType -> Countdown -> Sent -> Map` và không mất state khi đổi tab.
 * 2. **NavBackStackEntry scope** (mặc định của `viewModel(factory = ...)` bên trong `composable(...)`):
 *    Dùng cho các màn hình gắn với một sự kiện cụ thể theo tham số route như
 *    `SosEventDetailScreen (sos_detail/{id})` và `ReceiverScreen (receiver/{id})`,
 *    để tự hủy state khi pop khỏi back stack.
 */
class SosViewModelFactory(
    private val container: AppContainer,
    private val creators: Map<Class<out ViewModel>, (AppContainer, CreationExtras) -> ViewModel> = emptyMap(),
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val creator = creators[modelClass]
            ?: throw IllegalArgumentException(
                "Chưa đăng ký ViewModel ${modelClass.name} trong SosViewModelFactory",
            )
        return creator(container, extras) as T
    }
}

@Composable
fun rememberAppContainer(): AppContainer {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        (context as SosApplication).container
    }
}

@Composable
inline fun <reified VM : ViewModel> rememberViewModelFactory(
    crossinline creator: (AppContainer) -> VM,
): ViewModelProvider.Factory {
    val container = rememberAppContainer()
    return remember(container) {
        SosViewModelFactory(
            container = container,
            creators = mapOf(VM::class.java to { c, _ -> creator(c) }),
        )
    }
}

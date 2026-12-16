package com.example.sossafe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.sossafe.ui.theme.SosSafeTheme
import com.example.sossafe.ui.viewmodel.ContactsViewModel

class MainActivity : ComponentActivity() {
    private val contactsViewModel: ContactsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Giao diện sáng cố định, thanh trạng thái trong suốt với biểu tượng tối
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        setContent {
            SosSafeTheme {
                SosSafeApp(contactsViewModel)
            }
        }
    }
}

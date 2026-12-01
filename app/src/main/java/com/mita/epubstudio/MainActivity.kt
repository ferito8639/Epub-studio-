package com.mita.epubstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                EpubStudioApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubStudioApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    var isPersian by remember { mutableStateOf(true) }

    val layoutDirection = if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (isPersian) {
                                if (selectedTab == 0) "خواننده EPUB" else "تبدیل PDF به EPUB"
                            } else {
                                if (selectedTab == 0) "EPUB Reader" else "PDF to EPUB Converter"
                            }
                        )
                    },
                    actions = {
                        TextButton(onClick = { isPersian = !isPersian }) {
                            Text(if (isPersian) "EN" else "فا")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Book, contentDescription = null) },
                        label = { Text(if (isPersian) "کتابخانه و خواننده" else "Reader") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Transform, contentDescription = null) },
                        label = { Text(if (isPersian) "تبدیل PDF" else "Converter") }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                if (selectedTab == 0) {
                    Text(
                        text = if (isPersian) "بخش EPUB Reader آماده توسعه است" else "EPUB Reader Section",
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    Text(
                        text = if (isPersian) "بخش PDF to EPUB Converter آماده توسعه است" else "PDF Converter Section",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

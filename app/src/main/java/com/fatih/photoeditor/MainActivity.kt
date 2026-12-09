package com.fatih.photoeditor

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.fatih.photoeditor.ui.AppRoot
import com.fatih.photoeditor.ui.EditorViewModel
import com.fatih.photoeditor.ui.theme.PhotoEditorTheme

class MainActivity : ComponentActivity() {
    private val viewModel: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            PhotoEditorTheme { AppRoot(viewModel) }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.refreshGallery()
    }
}

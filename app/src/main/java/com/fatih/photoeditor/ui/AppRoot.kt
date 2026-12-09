package com.fatih.photoeditor.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fatih.photoeditor.data.GalleryAccess
import com.fatih.photoeditor.ui.editor.EditorScreen
import com.fatih.photoeditor.ui.gallery.GalleryScreen
import com.fatih.photoeditor.ui.home.HomeScreen
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun AppRoot(vm: EditorViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.openPhoto(uri)
    }
    val accessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshGallery()
    }
    val pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val requestAccess = { accessLauncher.launch(GalleryAccess.permissions()) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    BackHandler(enabled = state.screen != Screen.HOME || state.export !is com.fatih.photoeditor.export.ExportState.Hidden) {
        vm.onBack()
    }

    Scaffold(
        containerColor = PP.Charcoal,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AnimatedContent(
                targetState = state.screen,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Screen.HOME -> HomeScreen(
                        state = state,
                        onOpenGallery = { vm.navigate(Screen.GALLERY) },
                        onPickPhoto = pickPhoto,
                        onRequestAccess = requestAccess,
                        onOpenPhoto = { vm.openPhoto(it.uri, it.name) },
                    )
                    Screen.GALLERY -> GalleryScreen(
                        state = state,
                        onBack = { vm.navigate(Screen.HOME) },
                        onPickPhoto = pickPhoto,
                        onRequestAccess = requestAccess,
                        onSelectAlbum = vm::selectAlbum,
                        onOpenPhoto = { vm.openPhoto(it.uri, it.name) },
                    )
                    Screen.EDITOR -> EditorScreen(state = state, vm = vm)
                }
            }
            if (state.loading) {
                Box(
                    Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(enabled = false) {},
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = PP.Lime) }
            }
        }
    }
}

package pe.yapevoice.business.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.YapeVoiceApp

/** Crea un ViewModel con acceso al [AppContainer] (sin librerías de inyección). */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(crossinline create: (AppContainer) -> VM): VM {
    val app = LocalContext.current.applicationContext as YapeVoiceApp
    return viewModel(factory = viewModelFactory { initializer { create(app.container) } })
}

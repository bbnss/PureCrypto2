package com.bbnss.purecrypto2.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bbnss.purecrypto2.SpeculaApp
import com.bbnss.purecrypto2.di.AppContainer

/** ViewModel factory with access to the app's [AppContainer] (and SavedStateHandle via CreationExtras). */
inline fun <reified VM : ViewModel> appViewModelFactory(crossinline create: CreationExtras.(AppContainer) -> VM): ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as SpeculaApp
            create(app.container)
        }
    }

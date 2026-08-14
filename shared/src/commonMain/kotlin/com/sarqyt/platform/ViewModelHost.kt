package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.data.SarqytStore
import com.sarqyt.viewmodel.SarqytViewModel

/**
 * Единая точка создания ViewModel для обеих платформ. Хранилище создаётся один раз
 * на процесс: DataStore не допускает двух экземпляров поверх одного файла.
 */
private val store: SarqytStore by lazy { SarqytStore(dataStoreFilePath()) }

@Composable
fun rememberSarqytViewModel(): SarqytViewModel =
    viewModel { SarqytViewModel(store) }

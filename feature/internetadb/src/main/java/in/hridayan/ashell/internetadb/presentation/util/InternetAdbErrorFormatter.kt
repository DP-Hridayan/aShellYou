package `in`.hridayan.ashell.internetadb.presentation.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.presentation.utils.toDisplayMessage

@Composable
fun InternetAdbError.toDisplayMessage(): String = toDisplayMessage(LocalResources.current)

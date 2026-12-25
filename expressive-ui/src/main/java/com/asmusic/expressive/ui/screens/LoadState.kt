package com.asmusic.expressive.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Success<T>(
        val value: T,
    ) : LoadState<T>

    data class Failure(
        val message: String,
    ) : LoadState<Nothing>
}

@Composable
fun <T> rememberLoad(
    vararg keys: Any?,
    loader: suspend () -> T,
): LoadState<T> {
    var state by remember(*keys) { mutableStateOf<LoadState<T>>(LoadState.Loading) }
    LaunchedEffect(*keys) {
        state = LoadState.Loading
        state =
            try {
                LoadState.Success(loader())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                LoadState.Failure(throwable.message ?: "加载失败")
            }
    }
    return state
}

fun Throwable.readableMessage(fallback: String = "加载失败"): String = message?.takeIf { it.isNotBlank() } ?: fallback

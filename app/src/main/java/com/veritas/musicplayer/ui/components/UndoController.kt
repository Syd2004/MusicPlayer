package com.veritas.musicplayer.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pure batching state for combining rapid undoable actions (e.g. swiping 3 songs in a row)
 * and restoring them all in reverse (LIFO) order.
 */
class UndoBatcher {
    private var activeKey: String? = null
    private val actions = mutableListOf<suspend () -> Unit>()

    val count: Int get() = actions.size
    val currentKey: String? get() = activeKey

    /**
     * Records a new undo action. If [key] matches the active batch, it is appended to that batch;
     * otherwise the previous batch is replaced. Returns the new batch size.
     */
    fun record(key: String?, onUndo: suspend () -> Unit): Int {
        if (key == null || key != activeKey) {
            activeKey = key
            actions.clear()
        }
        actions.add(onUndo)
        return actions.size
    }

    /**
     * Drains all pending undo actions in LIFO order and clears the batch.
     */
    fun drainUndoActions(): List<suspend () -> Unit> {
        val result = actions.asReversed().toList()
        clear()
        return result
    }

    fun clear() {
        activeKey = null
        actions.clear()
    }
}

/**
 * App-level undo snackbar coordinator. Executes undo restores on [appScope] so they survive
 * navigating away from the screen that triggered the removal.
 */
class UndoController(
    private val snackbarHostState: SnackbarHostState,
    private val appScope: CoroutineScope,
) {
    private val batcher = UndoBatcher()
    private var snackbarJob: Job? = null

    fun showUndo(
        message: String,
        onUndo: suspend () -> Unit,
    ) {
        batcher.record(key = null, onUndo = onUndo)
        showCurrentSnackbar(message)
    }

    fun showBatchedUndo(
        batchKey: String,
        firstMessage: String,
        batchedMessage: (Int) -> String,
        onUndoItem: suspend () -> Unit,
    ) {
        val count = batcher.record(key = batchKey, onUndo = onUndoItem)
        val message = if (count == 1) firstMessage else batchedMessage(count)
        showCurrentSnackbar(message)
    }

    /**
     * For playlist snapshot-based batching: keeps the first snapshot of the active batch so
     * undoing restores all removed rows in a single transaction.
     */
    fun showSnapshotBatchedUndo(
        batchKey: String,
        firstMessage: String,
        batchedMessage: (Int) -> String,
        onUndoFirstSnapshot: suspend () -> Unit,
    ) {
        val isContinuing = batcher.currentKey == batchKey && batcher.count > 0
        val count = if (isContinuing) {
            batcher.record(key = batchKey, onUndo = {})
        } else {
            batcher.record(key = batchKey, onUndo = onUndoFirstSnapshot)
        }
        val message = if (count == 1) firstMessage else batchedMessage(count)
        showCurrentSnackbar(message)
    }

    private fun showCurrentSnackbar(message: String) {
        snackbarJob?.cancel()
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarJob = appScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                val pending = batcher.drainUndoActions()
                for (action in pending) {
                    action()
                }
            } else {
                batcher.clear()
            }
        }
    }
}

package app.infiniflow.dictation.models

import android.content.Context
import app.infiniflow.dictation.ai.LlmCleaner
import app.infiniflow.dictation.asr.AsrRouter
import java.io.IOException

/**
 * Deletes an installed offline pack. Unloads the model from memory first, so the files are not
 * held open, then removes the whole pack directory, including any partial download.
 * Refuses while that pack is downloading.
 */
object PackRemover {
    @Synchronized
    fun remove(ctx: Context, pack: String) {
        if (ModelManager.isDownloading(pack)) {
            throw IOException("Wait for the download to finish, or cancel it, before deleting.")
        }
        if (LlmCleaner.isCleanupPack(pack)) LlmCleaner.unload() else AsrRouter.unloadOffline(pack)

        val dir = ModelManager.packDir(ctx, pack)
        if (!dir.exists()) return
        if (!dir.deleteRecursively()) {
            throw IOException("Could not delete every file. Try again, or clear the app's storage.")
        }
    }
}

package com.shiftandchangemedia.filemi.data.tools

import com.shiftandchangemedia.filemi.model.BatchRenameRule
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.model.RenameCaseMode
import com.shiftandchangemedia.filemi.model.RenamePreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class BatchRenamer {

    fun preview(items: List<FileItem>, rule: BatchRenameRule): List<RenamePreview> {
        val rawNames = items.mapIndexed { index, item ->
            val ext = if (!item.isDirectory && item.name.contains('.')) {
                "." + item.name.substringAfterLast('.')
            } else {
                ""
            }
            var base = if (ext.isNotEmpty()) item.name.removeSuffix(ext) else item.name

            if (rule.findText.isNotEmpty()) {
                base = if (rule.useRegex) {
                    runCatching { Regex(rule.findText).replace(base, rule.replaceText) }.getOrDefault(base)
                } else {
                    base.replace(rule.findText, rule.replaceText)
                }
            }

            base = when (rule.caseMode) {
                RenameCaseMode.KEEP -> base
                RenameCaseMode.LOWERCASE -> base.lowercase(Locale.US)
                RenameCaseMode.UPPERCASE -> base.uppercase(Locale.US)
                RenameCaseMode.TITLE_CASE -> base.split(" ", "_", "-").joinToString(" ") { word ->
                    word.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
                }
            }

            val seq = if (rule.addNumbering) {
                "_" + (rule.startNumber + index).toString().padStart(rule.numberPadding.coerceIn(1, 6), '0')
            } else {
                ""
            }

            val finalName = "${rule.prefix}$base${rule.suffix}$seq$ext".trim()
            item to (if (finalName.isBlank()) item.name else finalName)
        }

        val nameCounts = rawNames.groupingBy { it.second.lowercase(Locale.US) }.eachCount()
        return rawNames.map { (item, newName) ->
            val parent = File(item.path).parentFile
            val existingConflict = newName != item.name && parent != null && File(parent, newName).exists()
            val duplicateInBatch = (nameCounts[newName.lowercase(Locale.US)] ?: 0) > 1
            RenamePreview(
                original = item,
                newName = newName,
                hasConflict = existingConflict || duplicateInBatch
            )
        }
    }

    suspend fun apply(previews: List<RenamePreview>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = previews.filter { !it.hasConflict && it.newName != it.original.name }
            var renamed = 0
            valid.forEach { p ->
                val src = File(p.original.path)
                val dst = File(src.parentFile, p.newName)
                if (src.exists() && !dst.exists() && src.renameTo(dst)) {
                    renamed++
                }
            }
            renamed
        }
    }
}

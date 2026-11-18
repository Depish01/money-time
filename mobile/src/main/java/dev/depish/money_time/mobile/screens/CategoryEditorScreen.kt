package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.icons.categoryIconNames
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel

/** The watch shows the name in the middle of the dial; longer ones no longer fit there. */
private const val MAX_CATEGORY_NAME_LENGTH = 20

/**
 * [categoryId] null creates a category of [type]. The type of an existing category is fixed:
 * switching it would silently turn its past expenses into income or the other way round.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoryEditorScreen(
    viewModel: MobileFinanceViewModel,
    categoryId: String?,
    type: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val all by viewModel.allCategories.collectAsStateWithLifecycle()
    val existing = categoryId?.let { id -> all.firstOrNull { it.id == id } }
    val sameType = all.filter { !it.deleted && it.type == type }

    var name by remember(categoryId) { mutableStateOf("") }
    var icon by remember(categoryId) { mutableStateOf<String?>(null) }
    var loaded by remember(categoryId) { mutableStateOf(false) }
    var nameTouched by remember(categoryId) { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }

    // The category list arrives asynchronously; take the starting values from it exactly once.
    LaunchedEffect(categoryId, all.isNotEmpty()) {
        if (loaded || all.isEmpty()) return@LaunchedEffect
        if (categoryId != null && existing == null) {
            onClose()
            return@LaunchedEffect
        }
        name = existing?.name.orEmpty()
        icon = existing?.icon
            ?: categoryIconNames.firstOrNull { candidate -> sameType.none { it.icon == candidate } }
            ?: categoryIconNames.last()
        loaded = true
    }

    val nameError = categoryNameError(name, sameType, excludeId = categoryId)
    // The last active category of a type cannot go: the watch dial and the editor need one.
    val canArchive = existing != null && !existing.deleted && sameType.size > 1
    val canSave = loaded && nameError == null && icon != null

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            existing != null -> "Категория"
                            type == TransactionType.EXPENSE.storageValue -> "Новая категория расходов"
                            else -> "Новая категория доходов"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (existing != null && !existing.deleted) {
                        IconButton(onClick = { confirmArchive = true }, enabled = canArchive) {
                            Icon(Icons.Filled.Archive, contentDescription = "В архив")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(MAX_CATEGORY_NAME_LENGTH)
                    nameTouched = true
                },
                label = { Text("Название") },
                singleLine = true,
                // An untouched empty field is not an error yet; a cleared one is.
                isError = nameTouched && nameError != null,
                supportingText = {
                    val error = nameError?.takeIf { nameTouched }
                    Text(error ?: "${name.length} / $MAX_CATEGORY_NAME_LENGTH")
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Column {
                Text(
                    text = "Иконка",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categoryIconNames.forEach { candidate ->
                        FilledTonalIconToggleButton(
                            checked = icon == candidate,
                            onCheckedChange = { icon = candidate },
                        ) {
                            Icon(categoryIconFor(candidate), contentDescription = null)
                        }
                    }
                }
            }

            if (existing != null && !canArchive && !existing.deleted) {
                Text(
                    text = "Это последняя категория такого типа, её нельзя убрать в архив",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    viewModel.saveCategory(
                        existing = existing,
                        name = name,
                        icon = icon ?: return@Button,
                        type = type,
                        onSaved = onClose,
                    )
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) {
                Text("Сохранить")
            }
        }
    }

    if (confirmArchive && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("Убрать «${existing.name}» в архив?") },
            text = {
                Text(
                    "Категория пропадёт из выбора на телефоне и на часах. Старые записи её " +
                        "сохранят, а вернуть категорию можно из архива на вкладке «Категории».",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmArchive = false
                    viewModel.setCategoryArchived(existing.id, archived = true)
                    onClose()
                }) { Text("В архив") }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = false }) { Text("Отмена") }
            },
        )
    }
}

/** Null when [name] is acceptable among the active categories of the same type. */
private fun categoryNameError(
    name: String,
    sameType: List<CategoryEntity>,
    excludeId: String?,
): String? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> "Введите название"
        sameType.any { it.id != excludeId && it.name.trim().equals(trimmed, ignoreCase = true) } ->
            "Такая категория уже есть"
        else -> null
    }
}

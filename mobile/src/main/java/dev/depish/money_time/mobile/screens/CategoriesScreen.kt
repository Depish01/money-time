package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue

/** [CategoriesScreen] as a page of its own, opened from the settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesSettingsScreen(
    viewModel: MobileFinanceViewModel,
    onEditCategory: (CategoryEntity) -> Unit,
    onAddCategory: (type: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Категории") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
    ) { innerPadding ->
        CategoriesScreen(
            viewModel = viewModel,
            onEditCategory = onEditCategory,
            onAddCategory = onAddCategory,
            contentPadding = innerPadding,
        )
    }
}

/**
 * Categories are managed on the phone only: it is the master, and every change here reaches the
 * watch through the sync. The expense order on this screen is the order of the watch dial.
 */
@Composable
fun CategoriesScreen(
    viewModel: MobileFinanceViewModel,
    onEditCategory: (CategoryEntity) -> Unit,
    onAddCategory: (type: String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var type by rememberSaveable { mutableStateOf(EXPENSE) }
    val expense by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val income by viewModel.incomeCategories.collectAsStateWithLifecycle()
    val all by viewModel.allCategories.collectAsStateWithLifecycle()

    val active = if (type == EXPENSE) expense else income
    val archived = all.filter { it.deleted && it.type == type }

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "type") {
            val options = listOf(EXPENSE to "Расходы", INCOME to "Доходы")
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                options.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = type == value,
                        onClick = { type = value },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(label)
                    }
                }
            }
        }

        item(key = "hint-$type") {
            Text(
                text = if (type == EXPENSE) {
                    "В этом порядке категории идут по кольцу на часах"
                } else {
                    "Доходы вводятся только на телефоне"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        items(active, key = { it.id }) { category ->
            val index = active.indexOf(category)
            CategoryListRow(
                category = category,
                onClick = { onEditCategory(category) },
                trailing = {
                    Row {
                        IconButton(
                            onClick = { viewModel.moveCategory(type, category.id, -1) },
                            enabled = index > 0,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Выше")
                        }
                        IconButton(
                            onClick = { viewModel.moveCategory(type, category.id, +1) },
                            enabled = index < active.lastIndex,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Ниже")
                        }
                    }
                },
                modifier = Modifier.animateItem(),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }

        item(key = "add") {
            OutlinedButton(
                onClick = { onAddCategory(type) },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Новая категория")
            }
        }

        if (archived.isNotEmpty()) {
            item(key = "archive-header") {
                Text(
                    text = "Архив",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
                Text(
                    text = "Не предлагаются при вводе, но старые записи их сохраняют",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            items(archived, key = { "archived-${it.id}" }) { category ->
                CategoryListRow(
                    category = category,
                    onClick = null,
                    dimmed = true,
                    trailing = {
                        TextButton(onClick = { viewModel.setCategoryArchived(category.id, archived = false) }) {
                            Text("Вернуть")
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun CategoryListRow(
    category: CategoryEntity,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    val contentColor =
        if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            headlineColor = contentColor,
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIconFor(category.icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        headlineContent = {
            Text(text = category.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = trailing,
    )
}

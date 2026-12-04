package io.github.yangwa85.watertick

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.data.DrinkConfig
import io.github.yangwa85.watertick.data.QuickAmounts
import io.github.yangwa85.watertick.data.RecordPreferences

@Composable
fun RecordPreferencesEditor(
    preferences: RecordPreferences,
    onSave: (RecordPreferences) -> Unit,
    onBack: () -> Unit,
) {
    var draft by remember(preferences) { mutableStateOf(preferences) }
    var editingDrink by remember { mutableStateOf<DrinkConfig?>(null) }
    var addingDrink by remember { mutableStateOf(false) }

    fun persistAndBack() {
        onSave(draft)
        onBack()
    }

    PlatformBackHandler(onBack = ::persistAndBack)

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = ::persistAndBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("饮品与常用量", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "记录页和提醒弹窗都会用这里的选项",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = ::persistAndBack) {
                    Text("完成")
                }
            }
        }

        item {
            EditorCard(title = "常用量") {
                draft.quickAmounts.forEach { amount ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "$amount ml",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(
                            onClick = {
                                val next = amount - QuickAmounts.STEP_ML
                                draft = draft.copy(
                                    quickAmounts = draft.quickAmounts.map {
                                        if (it == amount) next else it
                                    },
                                )
                            },
                            enabled = amount - QuickAmounts.STEP_ML >= QuickAmounts.MIN_ML &&
                                (amount - QuickAmounts.STEP_ML) !in draft.quickAmounts,
                        ) { Text("−50") }
                        TextButton(
                            onClick = {
                                val next = amount + QuickAmounts.STEP_ML
                                draft = draft.copy(
                                    quickAmounts = draft.quickAmounts.map {
                                        if (it == amount) next else it
                                    },
                                )
                            },
                            enabled = amount + QuickAmounts.STEP_ML <= QuickAmounts.MAX_ML &&
                                (amount + QuickAmounts.STEP_ML) !in draft.quickAmounts,
                        ) { Text("+50") }
                        if (draft.quickAmounts.size > 1) {
                            IconButton(
                                onClick = {
                                    draft = draft.copy(
                                        quickAmounts = draft.quickAmounts.filterNot { it == amount },
                                    )
                                },
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "删除常用量")
                            }
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )
                }
                if (draft.quickAmounts.size < QuickAmounts.MAX) {
                    TextButton(
                        onClick = {
                            val next = QuickAmounts.nextFor(draft.quickAmounts)
                            draft = draft.copy(
                                quickAmounts = (draft.quickAmounts + next).sorted(),
                            )
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("添加常用量")
                    }
                }
            }
        }

        item {
            EditorCard(title = "饮品") {
                draft.drinks.forEach { drink ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingDrink = drink }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    drinkIcon(drink.iconKey),
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(drink.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "默认 ${drink.defaultAmountMl} ml",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = !drink.hidden,
                            onCheckedChange = { visible ->
                                draft = draft.copy(
                                    drinks = draft.drinks.map {
                                        if (it.id == drink.id) it.copy(hidden = !visible) else it
                                    },
                                )
                            },
                        )
                        IconButton(onClick = { editingDrink = drink }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "编辑 ${drink.name}")
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { addingDrink = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("添加饮品")
                    }
                    TextButton(
                        onClick = {
                            draft = draft.copy(
                                drinks = draft.drinks.map {
                                    if (it.builtIn) it.copy(hidden = false) else it
                                },
                            )
                        },
                    ) {
                        Text("恢复内置饮品")
                    }
                }
            }
        }

        item {
            Text(
                "被隐藏的饮品不会出现在记录页，但仍会保留历史记录。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    val editing = editingDrink
    if (editing != null) {
        DrinkEditDialog(
            drink = editing,
            existing = draft.drinks,
            onDismiss = { editingDrink = null },
            onSave = { updated ->
                draft = draft.copy(
                    drinks = draft.drinks.map { if (it.id == updated.id) updated else it },
                )
                editingDrink = null
            },
            onDelete = if (!editing.builtIn) {
                {
                    draft = draft.copy(drinks = draft.drinks.filterNot { it.id == editing.id })
                    editingDrink = null
                }
            } else {
                null
            },
        )
    }
    if (addingDrink) {
        DrinkEditDialog(
            drink = null,
            existing = draft.drinks,
            onDismiss = { addingDrink = false },
            onSave = { created ->
                draft = draft.copy(drinks = draft.drinks + created)
                addingDrink = false
            },
            onDelete = null,
        )
    }
}

@Composable
private fun EditorCard(
    title: String,
    content: @Composable () -> Unit,
) {
    AppSection(title = title, contentPadding = PaddingValues(16.dp)) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrinkEditDialog(
    drink: DrinkConfig?,
    existing: List<DrinkConfig>,
    onDismiss: () -> Unit,
    onSave: (DrinkConfig) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by rememberSaveable(drink?.id) { mutableStateOf(drink?.name ?: "") }
    var amountInput by rememberSaveable(drink?.id) {
        mutableStateOf((drink?.defaultAmountMl ?: 250).toString())
    }
    var iconKey by rememberSaveable(drink?.id) { mutableStateOf(drink?.iconKey ?: "water") }
    val amount = amountInput.toIntOrNull()
    val trimmedName = name.trim()
    val duplicate = existing.any {
        it.id != drink?.id && it.name.equals(trimmedName, ignoreCase = true)
    }
    val valid = trimmedName.isNotBlank() &&
        amount != null && amount in 50..2000 &&
        !duplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (drink == null) "添加饮品" else "编辑饮品") },
        text = {
            DialogScrollableContent(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 12) name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("名称") },
                    singleLine = true,
                    isError = duplicate,
                    supportingText = { if (duplicate) Text("已有同名饮品") },
                )
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { input ->
                        if (input.length <= 4 && input.all(Char::isDigit)) {
                            amountInput = input
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("默认容量") },
                    suffix = { Text("ml") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = amount == null || amount !in 50..2000,
                    supportingText = { Text("可设置 50–2000 ml") },
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "water" to "水",
                        "coffee" to "咖啡",
                        "tea" to "茶",
                        "milk" to "牛奶",
                        "other" to "其他",
                    ).forEach { (key, label) ->
                        ChoiceChip(
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            label = label,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val target = drink
                    val created = DrinkConfig(
                        id = target?.id ?: "custom_${kotlinx.datetime.Clock.System.now().toEpochMilliseconds()}",
                        name = trimmedName,
                        iconKey = iconKey,
                        defaultAmountMl = amount ?: 250,
                        hidden = target?.hidden ?: false,
                        builtIn = target?.builtIn ?: false,
                    )
                    onSave(created)
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}


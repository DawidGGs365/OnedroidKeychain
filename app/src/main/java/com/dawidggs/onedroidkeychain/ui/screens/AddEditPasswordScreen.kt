package com.dawidggs.onedroidkeychain.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.dawidggs.onedroidkeychain.R
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import com.dawidggs.onedroidkeychain.util.passwords.PasswordGenerator
import com.dawidggs.onedroidkeychain.AppViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditPasswordScreen(
    viewModel: AppViewModel,
    entryId: Long?,
    onNavigateBack: () -> Unit
) {
    var entry by remember { mutableStateOf<PasswordEntry?>(null) }
    LaunchedEffect(entryId) {
        if (entryId != null && entryId != 0L) {
            entry = viewModel.listState.value.entries.firstOrNull { it.id == entryId }
        }
    }

    val isEditing = entryId != null && entryId != 0L

    val catGeneral  = stringResource(R.string.cat_general)
    val catWork     = stringResource(R.string.cat_work)
    val catSocial   = stringResource(R.string.cat_social)
    val catBanking  = stringResource(R.string.cat_banking)
    val catShopping = stringResource(R.string.cat_shopping)

    var title     by remember(entry) { mutableStateOf(entry?.title    ?: "") }
    var username  by remember(entry) { mutableStateOf(entry?.username ?: "") }
    var password  by remember(entry) { mutableStateOf(entry?.password ?: "") }
    var url       by remember(entry) { mutableStateOf(entry?.url      ?: "") }
    var notes     by remember(entry) { mutableStateOf(entry?.notes    ?: "") }
    var category  by remember(entry) { mutableStateOf(entry?.category ?: catGeneral) }
    var isFavorite by remember(entry) { mutableStateOf(entry?.isFavorite ?: false) }

    var passwordVisible      by remember { mutableStateOf(false) }
    var showGenerator        by remember { mutableStateOf(false) }
    var showCategoryDropdown by remember { mutableStateOf(false) }

    var genLength  by remember { mutableFloatStateOf(20f) }
    var genUpper   by remember { mutableStateOf(true) }
    var genLower   by remember { mutableStateOf(true) }
    var genDigits  by remember { mutableStateOf(true) }
    var genSymbols by remember { mutableStateOf(true) }

    val titleError    = title.isBlank()
    val passwordError = password.isBlank()

    val defaultCategories = remember(catGeneral, catWork, catSocial, catBanking, catShopping) {
        listOf(catGeneral, catWork, catSocial, catBanking, catShopping)
    }
    val categories = remember(defaultCategories) {
        viewModel.listState.value.categories.ifEmpty { defaultCategories }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (isEditing) R.string.add_pass_title_edit
                                        else           R.string.add_pass_title_add))
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = { isFavorite = !isFavorite }) {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            stringResource(R.string.action_favorite),
                            tint = if (isFavorite) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    TextButton(
                        onClick = {
                            if (!titleError && !passwordError) {
                                viewModel.saveEntry(
                                    PasswordEntry(
                                        id = entry?.id ?: 0L,
                                        title = title.trim(), username = username.trim(),
                                        password = password, url = url.trim(),
                                        notes = notes.trim(), category = category,
                                        isFavorite = isFavorite,
                                        createdAt = entry?.createdAt ?: System.currentTimeMillis()
                                    )
                                ) { onNavigateBack() }
                            }
                        },
                        enabled = !titleError && !passwordError
                    ) { Text(stringResource(R.string.common_save), fontWeight = FontWeight.Bold) }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text(stringResource(R.string.add_pass_field_title)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                isError = titleError && title.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            OutlinedTextField(
                value = username, onValueChange = { username = it },
                label = { Text(stringResource(R.string.add_pass_field_username)) },
                leadingIcon = { Icon(Icons.Outlined.Person, null) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text(stringResource(R.string.add_pass_field_password)) },
                    leadingIcon = { Icon(Icons.Outlined.Key, null) },
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    stringResource(R.string.add_pass_toggle_password))
                            }
                            IconButton(onClick = { showGenerator = !showGenerator }) {
                                Icon(Icons.Outlined.AutoAwesome, null)
                            }
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None
                                           else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = passwordError && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                if (password.isNotEmpty()) {
                    val strength = PasswordGenerator.calculateStrength(password)
                    val color = when (strength) {
                        PasswordGenerator.PasswordStrength.WEAK   -> MaterialTheme.colorScheme.error
                        PasswordGenerator.PasswordStrength.MEDIUM -> MaterialTheme.colorScheme.tertiary
                        else -> androidx.compose.ui.graphics.Color(0xFF4CAF50)
                    }
                    LinearProgressIndicator(
                        progress = { strength.fraction },
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                            .clip(MaterialTheme.shapes.small),
                        color = color
                    )
                    Text(stringResource(strength.labelRes),
                        style = MaterialTheme.typography.labelSmall, color = color)
                }
            }

            AnimatedVisibility(visible = showGenerator) {
                Card(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.add_pass_generator_title),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.add_pass_generator_length, genLength.toInt()),
                            style = MaterialTheme.typography.bodySmall)
                        Slider(value = genLength, onValueChange = { genLength = it },
                            valueRange = 8f..64f, steps = 55)
                        Row(modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            FilterChip(genUpper,   { genUpper   = !genUpper   }, label = { Text(stringResource(R.string.gen_charset_uppercase)) })
                            FilterChip(genLower,   { genLower   = !genLower   }, label = { Text(stringResource(R.string.gen_charset_lowercase)) })
                            FilterChip(genDigits,  { genDigits  = !genDigits  }, label = { Text(stringResource(R.string.gen_charset_digits_label)) })
                            FilterChip(genSymbols, { genSymbols = !genSymbols }, label = { Text(stringResource(R.string.gen_charset_symbols)) })
                        }
                        Button(
                            onClick = {
                                password = PasswordGenerator.generate(
                                    PasswordGenerator.Options(
                                        length    = genLength.toInt(),
                                        uppercase = genUpper, lowercase = genLower,
                                        digits    = genDigits, symbols   = genSymbols
                                    )
                                )
                                passwordVisible = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_generate))
                        }
                    }
                }
            }

            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { Text(stringResource(R.string.add_pass_field_url)) },
                leadingIcon = { Icon(Icons.Outlined.Link, null) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            ExposedDropdownMenuBox(
                expanded = showCategoryDropdown,
                onExpandedChange = { showCategoryDropdown = it }
            ) {
                OutlinedTextField(
                    value = category, onValueChange = { category = it },
                    label = { Text(stringResource(R.string.add_pass_field_category)) },
                    leadingIcon = { Icon(Icons.Outlined.Folder, null) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(showCategoryDropdown) },
                    modifier = Modifier.fillMaxWidth()
                        .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true),
                    singleLine = true
                )
                ExposedDropdownMenu(expanded = showCategoryDropdown,
                    onDismissRequest = { showCategoryDropdown = false }) {
                    categories.forEach { cat ->
                        DropdownMenuItem(text = { Text(cat) }, onClick = {
                            category = cat; showCategoryDropdown = false
                        })
                    }
                }
            }

            OutlinedTextField(
                value = notes, onValueChange = { notes = it },
                label = { Text(stringResource(R.string.add_pass_field_notes)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Notes, null) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp), maxLines = 5
            )

            Spacer(Modifier.height(32.dp))
        }
    }
}

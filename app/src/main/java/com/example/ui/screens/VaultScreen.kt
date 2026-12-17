package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.CreatorPlatform
import com.example.model.CreatorProject
import com.example.model.CreatorTone
import com.example.model.ProjectStatus
import com.example.viewmodel.CreatorStudioViewModel
import com.example.viewmodel.UiState

@Composable
fun VaultScreen(
    viewModel: CreatorStudioViewModel,
    onSwitchToStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedStatusFilter by rememberSaveable { mutableStateOf<ProjectStatus?>(null) }
    var activeProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewDialog by rememberSaveable { mutableStateOf(false) }

    val activeProject = (projectsState as? UiState.Success)?.data
        ?.firstOrNull { it.id == activeProjectId }

    if (activeProject != null) {
        ProjectDetailEditor(
            project = activeProject,
            onBack = { activeProjectId = null },
            onSave = { updated ->
                viewModel.updateProject(updated)
                activeProjectId = null
            },
            onDelete = {
                viewModel.deleteProject(activeProject.id)
                activeProjectId = null
            },
            onCopyAll = { text ->
                viewModel.notifyMessage("Full kit copied")
            },
            modifier = modifier,
        )
        return
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text(
                    text = "Creator Vault",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Cloud-synced scripts, hooks, and content pipeline",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search projects, hooks, or topics...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                    )
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_search_input"),
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedStatusFilter == null,
                    onClick = { selectedStatusFilter = null },
                    label = { Text("All") },
                    modifier = Modifier.testTag("vault_filter_all"),
                )
                ProjectStatus.entries.forEach { status ->
                    FilterChip(
                        selected = selectedStatusFilter == status,
                        onClick = {
                            selectedStatusFilter = if (selectedStatusFilter == status) null else status
                        },
                        label = { Text(status.label) },
                        modifier = Modifier.testTag("vault_filter_${status.name.lowercase()}"),
                    )
                }
            }

            when (val state = projectsState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is UiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                is UiState.Success -> {
                    val filtered = state.data.filter { project ->
                        val matchesStatus = selectedStatusFilter == null ||
                            project.statusEnum == selectedStatusFilter
                        val query = searchQuery.trim().lowercase()
                        val matchesQuery = query.isEmpty() ||
                            project.title.lowercase().contains(query) ||
                            project.topic.lowercase().contains(query) ||
                            project.hook.lowercase().contains(query)
                        matchesStatus && matchesQuery
                    }

                    if (filtered.isEmpty()) {
                        EmptyVaultCard(
                            hasProjects = state.data.isNotEmpty(),
                            onGoToStudio = onSwitchToStudio,
                            onNewProject = { showNewDialog = true },
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filtered, key = { it.id }) { project ->
                                ProjectVaultCard(
                                    project = project,
                                    onClick = { activeProjectId = project.id },
                                    onTogglePin = { viewModel.togglePin(project) },
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("new_project_fab"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "New project",
            )
        }
    }

    if (showNewDialog) {
        NewProjectDialog(
            onDismiss = { showNewDialog = false },
            onCreate = { title, topic, platform, tone ->
                viewModel.createBlankProject(title, topic, platform, tone)
                showNewDialog = false
            },
        )
    }
}

@Composable
private fun ProjectVaultCard(
    project: CreatorProject,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = project.platformEnum.shortTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = project.statusEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.testTag("pin_button_${project.id}"),
                ) {
                    Icon(
                        imageVector = if (project.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (project.pinned) "Unpin project" else "Pin project",
                        tint = if (project.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = project.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (project.hook.isNotBlank()) {
                Text(
                    text = project.hook,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectDetailEditor(
    project: CreatorProject,
    onBack: () -> Unit,
    onSave: (CreatorProject) -> Unit,
    onDelete: () -> Unit,
    onCopyAll: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val clipboard = LocalClipboardManager.current
    var title by remember(project.id) { mutableStateOf(project.title) }
    var hook by remember(project.id) { mutableStateOf(project.hook) }
    var script by remember(project.id) { mutableStateOf(project.script) }
    var caption by remember(project.id) { mutableStateOf(project.caption) }
    var cta by remember(project.id) { mutableStateOf(project.cta) }
    var status by remember(project.id) { mutableStateOf(project.statusEnum) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("detail_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Vault",
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            val combined = buildString {
                                appendLine(title)
                                appendLine()
                                if (hook.isNotBlank()) appendLine("HOOK: $hook\n")
                                if (script.isNotBlank()) appendLine("SCRIPT:\n$script\n")
                                if (caption.isNotBlank()) appendLine("CAPTION:\n$caption\n")
                                if (cta.isNotBlank()) appendLine("CTA: $cta")
                            }
                            clipboard.setText(AnnotatedString(combined.trim()))
                            onCopyAll(combined)
                        },
                        modifier = Modifier.testTag("detail_copy_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy full project",
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("detail_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete project",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ProjectStatus.entries.forEach { stage ->
                    FilterChip(
                        selected = status == stage,
                        onClick = { status = stage },
                        label = { Text(stage.label) },
                        modifier = Modifier.testTag("detail_status_${stage.name.lowercase()}"),
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 120) title = it },
                label = { Text("Project Title") },
                modifier = Modifier.fillMaxWidth().testTag("detail_title_input"),
            )

            OutlinedTextField(
                value = hook,
                onValueChange = { if (it.length <= 400) hook = it },
                label = { Text("Opening Hook") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("detail_hook_input"),
            )

            OutlinedTextField(
                value = script,
                onValueChange = { if (it.length <= 8000) script = it },
                label = { Text("Script / Thread") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("detail_script_input"),
            )

            OutlinedTextField(
                value = caption,
                onValueChange = { if (it.length <= 2200) caption = it },
                label = { Text("Caption") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("detail_caption_input"),
            )

            OutlinedTextField(
                value = cta,
                onValueChange = { if (it.length <= 300) cta = it },
                label = { Text("Call to Action") },
                modifier = Modifier.fillMaxWidth().testTag("detail_cta_input"),
            )

            if (project.thumbnailFeedback.isNotBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "PACING / AUDIT NOTES",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = project.thumbnailFeedback,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            Button(
                onClick = {
                    onSave(
                        project.copy(
                            title = title,
                            hook = hook,
                            script = script,
                            caption = caption,
                            cta = cta,
                            status = status.name,
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("detail_save_button"),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Changes")
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete project?") },
            text = { Text("This permanently removes \"${project.title}\" from your Creator Vault.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("confirm_delete_project"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, CreatorPlatform, CreatorTone) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(CreatorPlatform.YOUTUBE_SHORTS) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Content Idea") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 120) title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_project_title_input"),
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { if (it.length <= 300) topic = it },
                    label = { Text("Angle or brief") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("new_project_topic_input"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CreatorPlatform.entries.forEach { p ->
                        FilterChip(
                            selected = platform == p,
                            onClick = { platform = p },
                            label = { Text(p.shortTag) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, topic, platform, CreatorTone.ENERGETIC) },
                modifier = Modifier.testTag("create_project_confirm"),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun EmptyVaultCard(
    hasProjects: Boolean,
    onGoToStudio: () -> Unit,
    onNewProject: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = if (hasProjects) "No matching projects" else "Your Creator Vault is empty",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = if (hasProjects) {
                    "Try clearing your search or status filter."
                } else {
                    "Generate a script in Script Lab or capture a quick idea here."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onNewProject,
                    modifier = Modifier.testTag("empty_vault_new_idea"),
                ) {
                    Text("Quick Idea")
                }
                Button(
                    onClick = onGoToStudio,
                    modifier = Modifier.testTag("empty_vault_open_studio"),
                ) {
                    Text("Open Script Lab")
                }
            }
        }
    }
}

package com.ledgerline.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ledgerline.app.ui.components.PlaceholderScreenState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybookScreen(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        LargeTopAppBar(
            title = {
                Text(
                    text = "Playbook",
                    style = MaterialTheme.typography.headlineMedium,
                )
            },
            colors = TopAppBarDefaults.largeTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )
        PlaceholderScreenState(
            icon = Icons.Outlined.LibraryBooks,
            title = "Build your playbook",
            subtitle = "Define setups, rules checklists, and example charts to track their real performance.",
            modifier = Modifier.padding(bottom = 48.dp),
        )
    }
}

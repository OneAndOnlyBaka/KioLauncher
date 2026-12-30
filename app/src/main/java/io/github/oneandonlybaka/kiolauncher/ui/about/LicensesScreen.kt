// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.about

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R

/** The list of bundled libraries, one `group:name:version` to a line, written at build time. */
private const val MODULES_ASSET = "third_party.txt"

/** The licences whose full text can be read here. */
private val READABLE_LICENSES = listOf(Licenses.GPL, Licenses.APACHE, Licenses.BSD, Licenses.MIT0, Licenses.OFL, Licenses.CC_BY)

private fun readModules(context: Context): List<String> =
    runCatching { context.assets.open(MODULES_ASSET).bufferedReader().readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())

private fun readLicense(context: Context, name: String): String =
    runCatching { context.assets.open("licenses/$name.txt").bufferedReader().readText() }.getOrDefault("")

/** The launcher's own licence and those of everything built into it. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val modules = remember { readModules(context) }
    var reading by remember { mutableStateOf<String?>(null) }
    // The settings lie underneath: no touch may fall through to them and no field there may keep the keyboard open.
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    val page = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .clickable(interactionSource = null, indication = null) {}
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 32.dp)

    val open = reading
    if (open != null) {
        LicenseText(name = open, onBack = { reading = null }, modifier = page)
    } else {
        LicenseOverview(modules = modules, onRead = { reading = it }, onBack = onBack, modifier = page)
    }
}

/** The full text of one licence. */
@Composable
private fun LicenseText(name: String, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    val text = remember(name) { readLicense(context, name) }
    Column(modifier) {
        Header(name, onBack)
        LazyColumn {
            // In pieces: one text of this length would be laid out as a whole.
            items(text.split("\n\n")) { paragraph ->
                Text(
                    paragraph,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }
}

/** The launcher's own licence, the licences to read, and every bundled library with the licence it is under. */
@Composable
private fun LicenseOverview(modules: List<String>, onRead: (String) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    BackHandler(onBack = onBack)
    Column(modifier) {
        Header(stringResource(R.string.licenses), onBack)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Text(stringResource(R.string.licenses_own), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (name in READABLE_LICENSES) {
                        OutlinedButton(onClick = { onRead(name) }) { Text(name) }
                    }
                }
                Text(stringResource(R.string.licenses_libraries), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            item {
                LicensedRow(what = Licenses.FONT, license = Licenses.OFL, readable = true, onRead = onRead)
                LicensedRow(what = Licenses.ICONS, license = Licenses.APACHE, readable = true, onRead = onRead)
                LicensedRow(what = Licenses.PLACES, license = Licenses.CC_BY, readable = true, onRead = onRead)
            }
            items(Licenses.WAKE_WORD) { (what, license) ->
                LicensedRow(what = what, license = license, readable = true, onRead = onRead)
            }
            items(modules) { module ->
                val license = Licenses.of(module)
                LicensedRow(what = module, license = license, readable = license != Licenses.UNKNOWN, onRead = onRead)
            }
        }
    }
}

/** One thing built into the launcher and the licence it is under; a tap opens that licence where its text is at hand. */
@Composable
private fun LicensedRow(what: String, license: String, readable: Boolean, onRead: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = readable) { onRead(license) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        Text(license, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        TextButton(onClick = onBack) { Text(stringResource(R.string.back), style = MaterialTheme.typography.titleMedium) }
    }
}

package com.newelski.irremote

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OkColor = Color(0xFF1F9D63)
private val WarnColor = Color(0xFFE0A21B)
private val BadColor = Color(0xFFD64545)
private val HitColor = Color(0xFFFFD84D)
private val HitText = Color(0xFF3A2C00)

@Composable
fun AppUi(vm: AppVm) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF7AA2FF), onPrimary = Color(0xFF0D1A3A),
        background = Color(0xFF141413), surface = Color(0xFF141413),
        surfaceVariant = Color(0xFF262624), surfaceContainer = Color(0xFF1E1E1C),
        surfaceContainerHigh = Color(0xFF242422), surfaceContainerLow = Color(0xFF1B1B19),
    ) else lightColorScheme(
        primary = Color(0xFF3D6FE0), onPrimary = Color.White,
        background = Color(0xFFF7F6F2), surface = Color(0xFFF7F6F2),
        surfaceVariant = Color(0xFFECEAE4), surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF),
    )
    MaterialTheme(colorScheme = scheme) { Root(vm) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(vm: AppVm) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toastSeq) {
        val t = vm.toast
        if (vm.toastSeq > 0 && t != null) Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    }
    val view = LocalView.current
    DisposableEffect(vm.tab) {
        view.keepScreenOn = vm.tab == Screen.PLAY
        onDispose { }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFrom(uri)
    }

    Scaffold(
        topBar = { TopBar(vm) },
        bottomBar = {
            NavigationBar {
                listOf(
                    Triple(Screen.PLAY, "Play", Icons.Filled.PlayArrow),
                    Triple(Screen.REMOTES, "Remotes", Icons.AutoMirrored.Filled.List),
                    Triple(Screen.MAP, "Controller", Icons.Filled.Edit),
                    Triple(Screen.DEVICE, "Device", Icons.Filled.Settings),
                ).forEach { (t, label, icon) ->
                    NavigationBarItem(
                        selected = vm.tab == t,
                        onClick = { vm.switchTab(t) },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (vm.tab) {
                Screen.PLAY -> PlayScreen(vm)
                Screen.REMOTES -> RemotesScreen(vm)
                Screen.MAP -> MapScreen(vm)
                Screen.DEVICE -> DeviceScreen(vm,
                    onExport = { exportLauncher.launch("ir-remote-backup.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
            }
        }
    }

    val s = vm.sheet
    if (s != null) {
        ModalBottomSheet(
            onDismissRequest = { vm.closeSheet() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) { SheetContent(vm, s) }
    }
}

// ------------------------------------------------------------------ shared bits

@Composable
private fun TopBar(vm: AppVm) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("IR Remote", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        val (c, t) = when (vm.link) {
            Link.READY -> OkColor to "Uno ready"
            Link.STARTING -> WarnColor to "Uno starting"
            Link.NO_BRIDGE -> BadColor to "No bridge"
            Link.OFF -> BadColor to "Uno"
        }
        StatusChip(c, t)
        StatusChip(if (vm.padName != null) OkColor else BadColor, if (vm.padName != null) "Pad ready" else "Pad")
    }
}

@Composable
private fun StatusChip(color: Color, text: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
private fun AppCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

@Composable
private fun ProfilePicker(vm: AppVm, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(vm.data.profile.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose profile")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            vm.data.profiles.forEach { p ->
                DropdownMenuItem(text = { Text(p.name) }, onClick = { vm.setProfile(p.id); open = false })
            }
        }
    }
}

// ------------------------------------------------------------------ Play

@Composable
private fun PlayScreen(vm: AppVm) {
    val d = vm.data
    val mapped = INPUTS.filter { d.find(d.profile.map[it.id]) != null }.groupBy { it.group }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (vm.link != Link.READY) item {
            AppCard {
                Text("Not connected", fontWeight = FontWeight.SemiBold)
                Muted("Plug the Uno into the phone with the USB-C OTG adapter.")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.connect() }) { Text("Connect Uno") }
            }
        }
        item {
            AppCard {
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Muted("LAST COMMAND")
                    Text(vm.lastBig, fontSize = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.primary, lineHeight = 42.sp, modifier = Modifier.padding(top = 6.dp))
                    Muted(vm.lastSub)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("Profile", Modifier.padding(end = 10.dp))
                ProfilePicker(vm, Modifier.weight(1f))
            }
        }
        if (mapped.isEmpty()) item { Muted("Nothing mapped yet. Use the Controller tab.", Modifier.padding(16.dp)) }
        mapped.forEach { (group, inputs) ->
            item { SectionLabel(group) }
            item {
                AppCard {
                    inputs.forEachIndexed { i, inp ->
                        val (dev, code) = d.find(d.profile.map[inp.id])!!
                        val hit = vm.pressed[inp.id] == true
                        Row(
                            Modifier.fillMaxWidth().background(if (hit) HitColor else Color.Transparent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(inp.label, modifier = Modifier.weight(1f), color = if (hit) HitText else Color.Unspecified)
                            Text(dev.name, fontSize = 12.sp, color = if (hit) HitText else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Text(code.name, fontWeight = FontWeight.SemiBold, color = if (hit) HitText else Color.Unspecified)
                        }
                        if (i < inputs.size - 1) HorizontalDivider()
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Remotes

@Composable
private fun RemotesScreen(vm: AppVm) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Muted("Tap ▶ to test a code. “Learn button” copies a button from any IR remote.", Modifier.padding(horizontal = 4.dp)) }
        items(vm.data.devices, key = { it.id }) { dev ->
            AppCard {
                Row(Modifier.fillMaxWidth().clickable { vm.toggleDevice(dev.id) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(dev.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Muted("${dev.codes.size} buttons")
                    Icon(if (dev.open) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight, contentDescription = null)
                }
                if (dev.open) {
                    Spacer(Modifier.height(6.dp))
                    if (dev.codes.isEmpty()) Muted("No buttons yet.", Modifier.padding(vertical = 8.dp))
                    dev.codes.forEach { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name)
                                Text(c.describe(), fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { vm.tapCode(dev, c) }) { Icon(Icons.Filled.PlayArrow, contentDescription = "Test ${c.name}") }
                            IconButton(onClick = { vm.openEditCode(dev.id, c) }) { Icon(Icons.Filled.Edit, contentDescription = "Edit ${c.name}") }
                        }
                        HorizontalDivider()
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.openLearn(dev.id) }) { Text("Learn button") }
                        OutlinedButton(onClick = { vm.openEditCode(dev.id, null) }) { Text("Add by code") }
                    }
                    TextButton(onClick = { vm.openName("Rename remote", "dev", dev.name, dev.id, canDelete = true) }) { Text("Rename / delete remote") }
                }
            }
        }
        item { OutlinedButton(onClick = { vm.openName("Add a remote", "newDev", "") }) { Text("+ Add remote") } }
    }
}

// ------------------------------------------------------------------ Controller mapping

private sealed class MapItem {
    object Top : MapItem()
    data class Header(val group: String) : MapItem()
    data class Row(val input: InputDef) : MapItem()
    object Sens : MapItem()
}

@Composable
private fun MapScreen(vm: AppVm) {
    val list = remember {
        buildList {
            add(MapItem.Top)
            var last: String? = null
            INPUTS.forEach { if (it.group != last) { add(MapItem.Header(it.group)); last = it.group }; add(MapItem.Row(it)) }
            add(MapItem.Sens)
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(vm.selectedInput) {
        val id = vm.selectedInput ?: return@LaunchedEffect
        val idx = list.indexOfFirst { it is MapItem.Row && it.input.id == id }
        if (idx >= 0) state.animateScrollToItem(maxOf(0, idx - 2))
    }
    LazyColumn(state = state, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(list) { item ->
            when (item) {
                is MapItem.Top -> AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfilePicker(vm, Modifier.weight(1f))
                        TextButton(onClick = { vm.openName("Copy this profile as…", "newProfile", vm.data.profile.name + " copy") }) { Text("Copy") }
                        TextButton(onClick = {
                            vm.openName("Rename profile", "profile", vm.data.profile.name, canDelete = vm.data.profiles.size > 1)
                        }) { Text("Edit") }
                    }
                    Muted("Press any controller button to jump to it, then pick what it sends. Buttons don't send IR on this tab.")
                }
                is MapItem.Header -> SectionLabel(item.group)
                is MapItem.Row -> MapRow(vm, item.input)
                is MapItem.Sens -> SensCard(vm)
            }
        }
    }
}

@Composable
private fun MapRow(vm: AppVm, inp: InputDef) {
    val d = vm.data
    val found = d.find(d.profile.map[inp.id])
    val hit = vm.pressed[inp.id] == true
    val selected = vm.selectedInput == inp.id
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(if (hit) HitColor else MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
            .clickable { vm.selectedInput = inp.id }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(inp.label, color = if (hit) HitText else Color.Unspecified)
            Text(found?.first?.name ?: " ", fontSize = 12.sp, color = if (hit) HitText else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.width(170.dp)) {
                Text(found?.second?.name ?: "Not mapped", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose command for ${inp.label}")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("— Not mapped —") }, onClick = { vm.assign(inp.id, null); open = false })
                d.devices.forEach { dev ->
                    DropdownMenuItem(
                        text = { Text(dev.name.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                        onClick = {}, enabled = false,
                    )
                    dev.codes.forEach { c ->
                        DropdownMenuItem(text = { Text(c.name) }, onClick = { vm.assign(inp.id, "${dev.id}/${c.id}"); open = false })
                    }
                }
            }
        }
    }
}

@Composable
private fun SensCard(vm: AppVm) {
    var trig by remember(vm.data.sens.trigger) { mutableFloatStateOf(vm.data.sens.trigger) }
    var stick by remember(vm.data.sens.stick) { mutableFloatStateOf(vm.data.sens.stick) }
    Column {
        SectionLabel("Sensitivity")
        Spacer(Modifier.height(6.dp))
        AppCard {
            Muted("Triggers count as pressed past ${(trig * 100).toInt()}%")
            Slider(value = trig, onValueChange = { trig = it }, onValueChangeFinished = { vm.setTrigger(trig) }, valueRange = 0.1f..0.95f)
            Muted("Sticks count as pushed past ${(stick * 100).toInt()}%")
            Slider(value = stick, onValueChange = { stick = it }, onValueChangeFinished = { vm.setStick(stick) }, valueRange = 0.3f..0.95f)
        }
    }
}

// ------------------------------------------------------------------ Device

@Composable
private fun DeviceScreen(vm: AppVm, onExport: () -> Unit, onImport: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
    var cmd by remember { mutableStateOf("") }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionLabel("IR bridge (Uno)") }
        item {
            AppCard {
                val status = when (vm.link) {
                    Link.READY -> "Connected"
                    Link.STARTING -> "Starting…"
                    Link.NO_BRIDGE -> "No IR bridge found"
                    Link.OFF -> "Not connected"
                }
                KeyValue("Status", status)
                vm.fwVersion?.let { KeyValue("Bridge protocol", "v$it") }
                Spacer(Modifier.height(8.dp))
                if (vm.link == Link.OFF) Button(onClick = { vm.connect() }) { Text("Connect Uno") }
                else OutlinedButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
                Spacer(Modifier.height(6.dp))
                Muted("Plug the Uno into the phone with a USB-C OTG adapter. The Uno needs ir_bridge.ino uploaded.")
            }
        }
        item { SectionLabel("Controller") }
        item {
            AppCard {
                KeyValue("Status", if (vm.padName != null) "Connected" else "Not detected")
                vm.padName?.let { Muted(it) }
                Spacer(Modifier.height(6.dp))
                Text(vm.monitor, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                if (vm.padName == null) Muted("Pair the PS5 controller in Bluetooth settings (hold PS + Create), then press a button.")
            }
        }
        item { SectionLabel("Log") }
        item {
            AppCard {
                val scroll = rememberScrollState()
                LaunchedEffect(vm.log.size) { scroll.scrollTo(scroll.maxValue) }
                Box(Modifier.fillMaxWidth().height(200.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                    .padding(8.dp).verticalScroll(scroll)) {
                    Text(vm.log.joinToString("\n").ifEmpty { "Nothing yet." }, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = cmd, onValueChange = { cmd = it }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text("e.g. T NEC 0xC7EA 0x99", fontSize = 13.sp) })
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { if (vm.sendManual(cmd)) cmd = "" }) { Text("Send") }
                }
            }
        }
        item { SectionLabel("Backup") }
        item {
            AppCard {
                Muted("Export a copy of your remotes and mappings. Backups from the PC IR Hub can be imported here too.")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExport) { Text("Export") }
                    OutlinedButton(onClick = onImport) { Text("Import") }
                }
                TextButton(onClick = { vm.askReset() }) { Text("Reset to defaults", color = BadColor) }
            }
        }
        item { Muted("IR Remote $version", Modifier.padding(4.dp)) }
    }
}

@Composable
private fun KeyValue(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(k, modifier = Modifier.weight(1f))
        Text(v, fontWeight = FontWeight.SemiBold)
    }
}

// ------------------------------------------------------------------ Sheets

@Composable
private fun SheetContent(vm: AppVm, s: Sheet) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding().imePadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (s) {
            is Sheet.Learn -> LearnSheet(vm, s)
            is Sheet.EditCode -> EditCodeSheet(vm, s)
            is Sheet.Name -> {
                Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                NameField(vm, "Name")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.saveName() }) { Text("Save") }
                    if (s.canDelete) OutlinedButton(onClick = { vm.askDelete() }) { Text("Delete", color = BadColor) }
                    TextButton(onClick = { vm.closeSheet() }) { Text("Cancel") }
                }
            }
            is Sheet.Confirm -> {
                Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(s.text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.confirm() }, colors = ButtonDefaults.buttonColors(containerColor = BadColor, contentColor = Color.White)) { Text(s.yes) }
                    TextButton(onClick = { vm.closeSheet() }) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun NameField(vm: AppVm, label: String) {
    OutlinedTextField(
        value = vm.fName, onValueChange = { vm.fName = it.take(40); vm.fError = "" },
        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        isError = vm.fError.isNotEmpty(),
        supportingText = if (vm.fError.isNotEmpty()) { { Text(vm.fError) } } else null,
    )
}

@Composable
private fun LearnSheet(vm: AppVm, s: Sheet.Learn) {
    val dev = vm.data.devices.firstOrNull { it.id == s.dev }
    Text("Learn a button · ${dev?.name ?: ""}", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    if (vm.link != Link.READY) Text("The Uno isn't connected. Connect it on the Device tab first.", color = BadColor, fontSize = 14.sp)
    val cap = s.capture
    if (cap == null) {
        Column(
            Modifier.fillMaxWidth().border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator()
            Text("Point the remote at the IR receiver and press one button", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Muted("Hold it 15–30 cm from the receiver's dark dome.")
        }
        TextButton(onClick = { vm.closeSheet() }) { Text("Close") }
    } else {
        val dup = dev?.codes?.firstOrNull { it.sameAs(cap) }
        Column(
            Modifier.fillMaxWidth().border(2.dp, OkColor, RoundedCornerShape(16.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(if (s.seen > 1) "Got it · same code ${s.seen}×" else "Got it", fontWeight = FontWeight.SemiBold)
            Text(cap.describe(), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Muted(if (s.seen > 1) "Consistent. Ready to save." else "Press the same button again to double-check (optional).")
            if (dup != null) Text("Already saved in this remote as “${dup.name}”.", color = BadColor, fontSize = 13.sp)
        }
        NameField(vm, "Button name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.saveLearned() }) { Text("Save") }
            OutlinedButton(onClick = { vm.testLearned() }) { Text("Test") }
            TextButton(onClick = { vm.closeSheet() }) { Text("Cancel") }
        }
    }
}

@Composable
private fun EditCodeSheet(vm: AppVm, s: Sheet.EditCode) {
    Text(if (s.isNew) "Add a button by code" else "Edit button", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    NameField(vm, "Name")
    if (s.code.raw != null) {
        Muted("Raw code · ${s.code.raw.size} timings at ${s.code.rawKhz} kHz")
    } else {
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Protocol: ${vm.fProto}", modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                PROTOCOLS.forEach { p -> DropdownMenuItem(text = { Text(p) }, onClick = { vm.fProto = p; open = false }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(vm.fAddr, { vm.fAddr = it; vm.fError = "" }, label = { Text("Address") }, singleLine = true,
                placeholder = { Text("0xC7EA") }, modifier = Modifier.weight(1f))
            OutlinedTextField(vm.fCmd, { vm.fCmd = it; vm.fError = "" }, label = { Text("Command") }, singleLine = true,
                placeholder = { Text("0x99") }, modifier = Modifier.weight(1f))
            OutlinedTextField(vm.fBits, { vm.fBits = it; vm.fError = "" }, label = { Text("Bits") }, singleLine = true,
                placeholder = { Text("auto") }, modifier = Modifier.width(80.dp))
        }
    }
    if (vm.fError.isNotEmpty()) Text(vm.fError, color = BadColor, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.saveEdited() }) { Text("Save") }
        if (s.code.raw == null) OutlinedButton(onClick = { vm.testEdited() }) { Text("Test") }
        if (!s.isNew) OutlinedButton(onClick = { vm.deleteEdited() }) { Text("Delete", color = BadColor) }
    }
    TextButton(onClick = { vm.closeSheet() }) { Text("Cancel") }
}

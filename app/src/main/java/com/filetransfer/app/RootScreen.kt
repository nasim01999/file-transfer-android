package com.filetransfer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// الملفات اللي جاية من شير شيت أي تطبيق
object Incoming {
    var pending by mutableStateOf<List<PickedFile>>(emptyList())
}

sealed class Sheet {
    object Scan : Sheet()
    data class NewDevice(val url: String) : Sheet()
    data class Rename(val device: Device) : Sheet()
    data class EditLink(val device: Device) : Sheet()
    data class Send(val files: List<PickedFile>) : Sheet()
}

@Composable
fun RootScreen() {
    val ctx = LocalContext.current
    val view = LocalView.current
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var openDevice by remember { mutableStateOf<Device?>(null) }
    var editAfterClose by remember { mutableStateOf<Device?>(null) }
    var alert by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<Device?>(null) }
    var started by remember { mutableStateOf(false) }
    var autoDone by remember { mutableStateOf(false) }

    // اختيار ملف من الموبايل ورفعه على الجهاز
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val d = pickFor
        pickFor = null
        if (uri != null && d != null) {
            Uploader.enqueue(listOf(Files.describe(ctx, uri)), d)
        }
    }

    // الملف اللي جاي من شير شيت بيفتح شيت اختيار الجهاز
    LaunchedEffect(Incoming.pending) {
        if (Incoming.pending.isNotEmpty()) {
            autoDone = true
            openDevice = null
            delay(350)
            sheet = Sheet.Send(Incoming.pending)
            Incoming.pending = emptyList()
        }
    }

    // الشاشة تفضل شغالة والرفع شغال
    LaunchedEffect(Uploader.running) {
        view.keepScreenOn = Uploader.running
    }

    // رفع كان شغال والتطبيق اتقفل في النص
    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            if (Store.takeUnfinished()) {
                delay(600)
                alert = "الرفع اللي كان شغال المرة اللي فاتت مكملش. اتأكد إن الملفات وصلت على الكمبيوتر وجرّب تبعتها تاني."
            }
        }
    }

    // فتح الجهاز الوحيد تلقائيًا زي الآيفون
    LaunchedEffect(Store.devices.size) {
        if (!autoDone && Store.devices.size == 1) {
            autoDone = true
            openDevice = Store.devices[0]
        }
    }

    Box(Modifier.fillMaxSize().background(ft().bg)) {
        val d = openDevice
        if (d != null) {
            WebScreen(
                device = d,
                onClose = { openDevice = null },
                onSwitch = { openDevice = it },
                onEditLink = {
                    editAfterClose = d
                    openDevice = null
                }
            )
        } else {
            ListScreen(
                onScan = { sheet = Sheet.Scan },
                onAddLink = { sheet = Sheet.EditLink(Device("", "", "", null, null)) },
                onOpen = { openDevice = it },
                onRename = { sheet = Sheet.Rename(it) },
                onEditLink = { sheet = Sheet.EditLink(it) },
                onSendFile = { d2 -> pickFor = d2; pickFile.launch(arrayOf("*/*")) },
                onAlert = { alert = it }
            )
        }

        val fail = Uploader.failure
        if (fail != null) FailureCard(fail)

        when (val s = sheet) {
            is Sheet.Scan -> ScanScreen(
                onCode = { raw ->
                    sheet = null
                    val u = raw.trim().replace("/hub?", "/phone?")
                    val notLocal = Links.host(u)?.let { !Links.isLocalHost(it) } ?: false
                    val already = Store.devices.any { Links.splitToken(it.url).first == Links.splitToken(u).first }
                    if (!Links.isPairingURL(u)) {
                        alert = if (notLocal)
                            "الكيو آر ده مش عنوان على الشبكة المحلية. لازم يبقى زي http://192.168.x.x:800."
                        else
                            "ده مش كيو آر بتاع البرنامج. افتح البرنامج على الكمبيوتر وسكان الكيو آر اللي فيه."
                    } else if (already) {
                        alert = "الجهاز ده مضاف قبل كده"
                    } else {
                        sheet = Sheet.NewDevice(u)
                    }
                },
                onCancel = { sheet = null }
            )
            is Sheet.NewDevice -> NameSheet(
                title = "جهاز جديد",
                host = Links.hostText(s.url),
                initial = "",
                initialColor = Store.devices.size % palette.size,
                initialIcon = icons[0],
                onSave = { n, c, ic ->
                    Store.add(n, s.url, c, ic)
                    sheet = null
                    StatusChecker.refresh(Store.devices.toList())
                },
                onCancel = { sheet = null }
            )
            is Sheet.Rename -> NameSheet(
                title = "تعديل الجهاز",
                host = Links.hostText(s.device.url),
                initial = s.device.name,
                initialColor = Store.colorOf(s.device) % palette.size,
                initialIcon = Store.iconOf(s.device),
                onSave = { n, c, ic ->
                    Store.update(s.device.id, n, c, ic)
                    sheet = null
                },
                onCancel = { sheet = null }
            )
            is Sheet.EditLink -> LinkSheet(
                title = if (s.device.id.isEmpty()) "إضافة جهاز بالرابط" else "تعديل الرابط",
                initial = s.device.url,
                onSave = { u ->
                    if (s.device.id.isEmpty()) {
                        val name = Links.hostText(u)
                        Store.add(if (name.isEmpty()) "جهاز" else name, u, Store.devices.size % palette.size, icons[0])
                    } else {
                        Store.setUrl(s.device.id, u)
                    }
                    sheet = null
                    StatusChecker.refresh(Store.devices.toList())
                },
                onCancel = { sheet = null }
            )
            is Sheet.Send -> SendSheet(
                files = s.files,
                onScan = { sheet = Sheet.Scan },
                onCancel = { sheet = null }
            )
            null -> {}
        }
    }

    // «تعديل الرابط» من شاشة الخطأ: نقفل الجهاز الأول وبعدين نفتح التعديل
    LaunchedEffect(openDevice, editAfterClose) {
        val e = editAfterClose
        if (openDevice == null && e != null) {
            editAfterClose = null
            sheet = Sheet.EditLink(e)
        }
    }

    val a = alert
    if (a != null) {
        AlertDialog(
            onDismissRequest = { alert = null },
            confirmButton = {
                TextButton(onClick = { alert = null }) { Text("تمام") }
            },
            text = { Text(a) }
        )
    }
}

@Composable
private fun ListScreen(
    onScan: () -> Unit,
    onAddLink: () -> Unit,
    onOpen: (Device) -> Unit,
    onRename: (Device) -> Unit,
    onEditLink: (Device) -> Unit,
    onSendFile: (Device) -> Unit,
    onAlert: (String) -> Unit
) {
    val c = ft()
    val devices = Store.devices.toList()
    LaunchedEffect(devices.size) {
        while (true) {
            StatusChecker.refresh(Store.devices.toList())
            delay(45000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(onScan = onScan, onAddLink = onAddLink)
        if (Uploader.running) {
            UploadBanner()
        }
        val allOffline = devices.isNotEmpty() && devices.all {
            val s = StatusChecker.state[it.id]
            s != null && s != DeviceStatus.ONLINE
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (devices.isEmpty()) {
                item { EmptyView(onScan = onScan, onAddLink = onAddLink) }
            }
            if (allOffline) {
                item { OfflineBanner(devices) }
            }
            items(devices, key = { it.id }) { d ->
                DeviceCard(
                    device = d,
                    onOpen = { onOpen(d) },
                    onRename = { onRename(d) },
                    onEditLink = { onEditLink(d) },
                    onSendFile = { onSendFile(d) },
                    allOffline = allOffline
                )
            }
        }
    }
}

@Composable
private fun Header(onScan: () -> Unit, onAddLink: () -> Unit) {
    val c = ft()
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("أجهزتي", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.txt)
        Spacer(Modifier.width(12.dp))
        Box {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(c.fill)
                    .clickable { menu = true },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when (Store.theme) {
                        "light" -> "☀️"
                        "dark" -> "🌙"
                        else -> "◐"
                    },
                    fontSize = 18.sp
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("تلقائي (زي الموبايل)") }, onClick = {
                    Store.applyTheme("auto"); menu = false
                })
                DropdownMenuItem(text = { Text("فاتح ☀️") }, onClick = {
                    Store.applyTheme("light"); menu = false
                })
                DropdownMenuItem(text = { Text("داكن 🌙") }, onClick = {
                    Store.applyTheme("dark"); menu = false
                })
                DropdownMenuItem(text = { Text("إضافة بالرابط") }, onClick = {
                    menu = false
                    onAddLink()
                })
            }
        }
        Spacer(Modifier.weight(1f))
        if (Store.devices.isNotEmpty()) {
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(ft().accent)
                    .clickable { onScan() }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text("سكان QR", color = ft().onAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun EmptyView(onScan: () -> Unit, onAddLink: () -> Unit) {
    val c = ft()
    Column(
        Modifier.fillMaxWidth().padding(top = 50.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("\uD83D\uDDA5\uFE0F", fontSize = 44.sp)
        Spacer(Modifier.height(10.dp))
        Text("لسه مفيش أجهزة", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.txt)
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.accent)
                .clickable { onScan() }.padding(vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("سكان QR", color = c.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "افتح البرنامج على الكمبيوتر وسكان الكيو آر اللي فيه",
            fontSize = 13.sp, color = c.mut, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onAddLink) {
            Text("أو ضيف الرابط بإيدك", color = c.accent, fontSize = 13.sp)
        }
    }
}

@Composable
private fun OfflineBanner(devices: List<Device>) {
    val c = ft()
    val states = devices.mapNotNull { StatusChecker.state[it.id] }
    val text = when {
        states.isNotEmpty() && states.all { it == DeviceStatus.TOKEN_CHANGED } ->
            "الرابط اتغير على كل الأجهزة. اطلع كيو آر جديد من البرنامج."
        else -> "مفيش جهاز متاح دلوقتي. اتأكد إن الكمبيوتر شغال والبرنامج مفتوح."
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card)
            .border(1.dp, c.line, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⚠️", fontSize = 15.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.5.sp, color = c.mut, modifier = Modifier.weight(1f))
        TextButton(onClick = { StatusChecker.refresh(Store.devices.toList()) }) {
            Text("جرّب تاني", color = c.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DeviceCard(
    device: Device,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onEditLink: () -> Unit,
    onSendFile: () -> Unit,
    allOffline: Boolean
) {
    val c = ft()
    var menu by remember { mutableStateOf(false) }
    val st = StatusChecker.state[device.id]
    val color = palette[Store.colorOf(device) % palette.size]

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)
            .border(1.dp, c.line, RoundedCornerShape(20.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).clickable { onOpen() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(Store.iconOf(device), fontSize = 24.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(st)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        device.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.txt,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(Links.hostText(device.url), fontSize = 12.5.sp, color = c.mut, maxLines = 1)
                val q = quietStatusText(device.id, st, allOffline)
                if (!q.isNullOrEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        q, fontSize = 12.5.sp,
                        color = if (st == DeviceStatus.ONLINE) c.accent else c.mut,
                        maxLines = 1
                    )
                }
            }
        }
        Box {
            Box(
                Modifier.size(40.dp).clickable { menu = true },
                contentAlignment = Alignment.Center
            ) {
                Text("⋮", fontSize = 22.sp, color = c.mut)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("تعديل الاسم واللون") }, onClick = {
                    menu = false; onRename()
                })
                DropdownMenuItem(text = { Text("تعديل الرابط") }, onClick = {
                    menu = false; onEditLink()
                })
                DropdownMenuItem(text = { Text("ابعث ملف من الموبايل") }, onClick = {
                    menu = false; onSendFile()
                })
                DropdownMenuItem(text = { Text("حذف") }, onClick = {
                    menu = false
                    Store.remove(device.id)
                    StatusChecker.forget(device.id)
                })
            }
        }
    }
}

fun quietStatusText(id: String, st: DeviceStatus?, allOffline: Boolean): String? {
    return when (st) {
        DeviceStatus.ONLINE -> "شغال"
        DeviceStatus.TOKEN_CHANGED -> "الرابط اتغير"
        DeviceStatus.UNREACHABLE -> Store.lastSeenText(id) ?: (if (allOffline) "" else "مش متاح")
        else -> Store.lastSeenText(id)
    }
}

@Composable
fun StatusDot(st: DeviceStatus?) {
    val c = ft()
    val color = when (st) {
        DeviceStatus.ONLINE -> c.accent
        DeviceStatus.TOKEN_CHANGED, DeviceStatus.UNREACHABLE -> c.bad
        else -> c.mut.copy(alpha = 0.5f)
    }
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
fun UploadBanner() {
    val c = ft()
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)
            .clip(RoundedCornerShape(14.dp)).background(c.accent).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp), color = c.onAccent, strokeWidth = 2.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "بيبعت ${Uploader.currentName}",
                fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.onAccent, maxLines = 1
            )
            Text(
                "سيب التطبيق مفتوح لحد ما يخلص",
                fontSize = 11.sp, color = c.onAccent.copy(alpha = 0.85f)
            )
        }
        Text("${(Uploader.progress * 100).toInt()}%", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.onAccent)
    }
}

@Composable
private fun FailureCard(f: Uploader.Failure) {
    val c = ft()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(28.dp).clip(RoundedCornerShape(20.dp))
                .background(c.card).border(1.dp, c.line, RoundedCornerShape(20.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("⚠️", fontSize = 34.sp)
            Spacer(Modifier.height(8.dp))
            Text("الملف مبعوتش", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.txt)
            Spacer(Modifier.height(6.dp))
            Text(f.file.name, fontSize = 12.5.sp, color = c.txt, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(f.message, fontSize = 12.5.sp, color = c.mut, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.accent)
                    .clickable { Uploader.retry() }.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("جرّب تاني", color = c.onAccent, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill)
                    .clickable { Uploader.dismiss() }.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("بعدين", color = c.txt)
            }
        }
    }
}

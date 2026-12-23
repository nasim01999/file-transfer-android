package com.filetransfer.app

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun SheetShell(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val c = ft()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable { onDismiss() }
            )
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(c.card)
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
fun FtField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    url: Boolean = false
) {
    val c = ft()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(hint, color = c.mut, fontSize = 14.sp) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (url) KeyboardType.Uri else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.txt,
            unfocusedTextColor = c.txt,
            cursorColor = c.accent,
            focusedBorderColor = c.accent,
            unfocusedBorderColor = c.line,
            focusedContainerColor = c.fill,
            unfocusedContainerColor = c.fill
        )
    )
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    val c = ft()
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.accent)
            .clickable { onClick() }.padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = c.onAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    val c = ft()
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill)
            .clickable { onClick() }.padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = c.txt, fontSize = 15.sp)
    }
}

@Composable
fun NameSheet(
    title: String,
    host: String,
    initial: String,
    initialColor: Int,
    initialIcon: String,
    onSave: (String, Int, String) -> Unit,
    onCancel: () -> Unit
) {
    val c = ft()
    var text by remember { mutableStateOf(initial) }
    var color by remember { mutableStateOf(if (initialColor < 0) 0 else initialColor % palette.size) }
    var icon by remember { mutableStateOf(if (icons.contains(initialIcon)) initialIcon else icons[0]) }

    SheetShell(onDismiss = onCancel) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.txt)
        Spacer(Modifier.height(4.dp))
        Text(host, fontSize = 12.5.sp, color = c.mut)
        Spacer(Modifier.height(14.dp))
        FtField(value = text, onValueChange = { text = it }, hint = "اسم الجهاز (مثلًا: لابتوب البيت)")
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (i in palette.indices) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(palette[i])
                        .then(
                            if (color == i) Modifier.border(2.dp, c.txt, CircleShape) else Modifier
                        )
                        .clickable { color = i }
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ic in icons) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (icon == ic) palette[color].copy(alpha = 0.35f) else c.fill)
                        .clickable { icon = ic },
                    contentAlignment = Alignment.Center
                ) {
                    Text(ic, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("إلغاء", onCancel) }
            Box(Modifier.weight(1f)) {
                PrimaryButton("حفظ") {
                    val n = text.trim()
                    if (n.isNotEmpty()) onSave(n, color, icon)
                }
            }
        }
    }
}

@Composable
fun LinkSheet(
    title: String,
    initial: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    val c = ft()
    var text by remember { mutableStateOf(initial) }
    var bad by remember { mutableStateOf(false) }

    SheetShell(onDismiss = onCancel) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.txt)
        Spacer(Modifier.height(6.dp))
        Text(
            "حطّ الرابط اللي في البرنامج على الكمبيوتر. لو الرابط فيه توكن جديد هيتحفظ لوحده.",
            fontSize = 12.5.sp, color = c.mut
        )
        Spacer(Modifier.height(14.dp))
        FtField(
            value = text,
            onValueChange = { text = it; bad = false },
            hint = "http://192.168.1.5:800/phone",
            url = true
        )
        if (bad) {
            Spacer(Modifier.height(6.dp))
            Text(
                "الرابط لازم يبقى http على عنوان الشبكة المحلية، زي 192.168.1.5:800.",
                fontSize = 12.5.sp, color = c.bad
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("إلغاء", onCancel) }
            Box(Modifier.weight(1f)) {
                PrimaryButton("حفظ") {
                    val u = text.trim()
                    val h = Links.host(u)
                    val ok = h != null && Links.isLocalHost(h) && u.startsWith("http", true)
                    if (!ok) bad = true else onSave(u)
                }
            }
        }
    }
}

@Composable
fun SendSheet(
    files: List<PickedFile>,
    onScan: () -> Unit,
    onCancel: () -> Unit
) {
    val c = ft()
    val devices = Store.devices.toList()

    SheetShell(onDismiss = onCancel) {
        Text("ابعت الملف فين؟", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.txt)
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill).padding(12.dp)
        ) {
            Text(
                if (files.size == 1) files[0].name else "${files.size} ملفات",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.txt, maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (files.size == 1) Files.sizeText(files[0].size) else "",
                fontSize = 11.sp, color = c.mut
            )
        }
        Spacer(Modifier.height(14.dp))

        if (devices.isEmpty()) {
            Text("لسه مفيش أجهزة محفوظة", fontSize = 12.5.sp, color = c.mut)
            Spacer(Modifier.height(10.dp))
            PrimaryButton("سكان QR", onScan)
            Spacer(Modifier.height(10.dp))
            Text(
                "افتح البرنامج على الكمبيوتر، سكان الكيو آر اللي فيه، وبعدها ابعت الملف تاني.",
                fontSize = 11.5.sp, color = c.mut, textAlign = TextAlign.Center
            )
        } else {
            if (Uploader.running) {
                Text(
                    "فيه رفع شغال دلوقتي — الملف ده هيتبعت لوحده بعد ما يخلص.",
                    fontSize = 11.5.sp, color = c.mut
                )
                Spacer(Modifier.height(8.dp))
            }
            Column(
                Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (d in devices) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill)
                            .clickable {
                                Uploader.enqueue(files, d)
                                onCancel()
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(StatusChecker.state[d.id])
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                                .background(palette[Store.colorOf(d) % palette.size].copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(Store.iconOf(d), fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.txt, maxLines = 1)
                            Text(Links.hostText(d.url), fontSize = 11.sp, color = c.mut, maxLines = 1)
                        }
                        Text("➤", fontSize = 14.sp, color = c.accent)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("الملف بيروح لفولدر from_phone على الكمبيوتر.", fontSize = 11.5.sp, color = c.mut)
        }
        Spacer(Modifier.height(16.dp))
        GhostButton("إلغاء", onCancel)
    }
}

package com.vidora.app.ui.components

import com.vidora.app.ui.theme.LiquidSwitch as Switch

import com.vidora.app.ui.theme.LiquidTextButton as TextButton

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vidora.app.download.DownloadSchedule
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun ScheduleOptions(value: DownloadSchedule, onChange: (DownloadSchedule) -> Unit) {
    val context = LocalContext.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = {
                val c = Calendar.getInstance().apply { if (value.at > System.currentTimeMillis()) timeInMillis = value.at }
                DatePickerDialog(context, { _, y, m, d ->
                    c.set(y, m, d)
                    TimePickerDialog(context, { _, h, min ->
                        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, min); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
                        if (c.timeInMillis > System.currentTimeMillis()) onChange(value.copy(at = c.timeInMillis))
                        else android.widget.Toast.makeText(context, "Choose a future time", android.widget.Toast.LENGTH_SHORT).show()
                    }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context)).show()
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = System.currentTimeMillis() }.show()
            }) { Text(if (value.at == 0L) "Choose start time" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(value.at))) }
            if (value.at > 0) TextButton(onClick = { onChange(value.copy(at = 0)) }) { Text("Now") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Unmetered network (Wi-Fi)", Modifier.weight(1f).padding(top = 12.dp)); Switch(value.wifiOnly, { onChange(value.copy(wifiOnly = it)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Only while charging", Modifier.weight(1f).padding(top = 12.dp)); Switch(value.charging, { onChange(value.copy(charging = it)) })
        }
        Text("Earliest start, not an alarm. Android may defer work until time, network and battery conditions allow.", style = MaterialTheme.typography.bodySmall)
    }
}

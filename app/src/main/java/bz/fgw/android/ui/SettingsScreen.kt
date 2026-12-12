package bz.fgw.android.ui

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bz.fgw.android.data.FilterPreferences
import bz.fgw.android.data.CheckStatus
import bz.fgw.android.data.FeedState
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsScreen(
    state: FeedState,
    text: UiText,
    model: FeedViewModel,
    notificationsAvailable: Boolean,
    refreshing: Boolean,
    notificationChange: (Boolean) -> Unit,
    notificationSettings: () -> Unit,
    initialPage: String? = null,
) {
    var page by rememberSaveable(initialPage) { mutableStateOf(initialPage) }
    var search by rememberSaveable { mutableStateOf("") }
    fun goBack() {
        page = when (page) {
            "country" -> "catalog"
            "policy" -> "privacy"
            else -> null
        }
    }
    BackHandler(enabled = page != null, onBack = ::goBack)
    var quietError by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf<String?>(null) }
    val policyTitle = text.choose("Политика конфиденциальности", "Privacy policy")
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var testBusy by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var reportCopied by remember { mutableStateOf<Boolean?>(null) }
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    val uriHandler = LocalUriHandler.current
    val logging by model.loggingEnabled.collectAsStateWithLifecycle()
    var logSaved by remember { mutableStateOf<Boolean?>(null) }
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try {
                val report = model.detailedReport(version)
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(report) }
                }
                logSaved = true
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { logSaved = false }
        }
    }
    val configuration = LocalConfiguration.current
    val pickTime: (Int, (Int) -> Unit) -> Unit = { minute, save ->
        val localizedContext = ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Dialog_Alert).apply {
            applyOverrideConfiguration(Configuration(configuration).apply { setLocale(text.locale) })
        }
        TimePickerDialog(localizedContext, { _, hour, minutes -> save(hour * 60 + minutes) }, minute / 60, minute % 60, true).show()
    }
    val destinations = remember(text, version) { settingsDestinations(text, version) }
    var countryQuery by rememberSaveable { mutableStateOf("") }
    val countries = remember(page, text.language) {
        if (page == "country") Locale.getISOCountries().sortedBy(text::country) else emptyList()
    }
    var markQuery by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page != null) IconButton(onClick = ::goBack) {
                AppIcon("back", label = text.back)
            }
            Text(
                when (page) {
                    "country" -> text.choose("Страна каталога", "Catalog country")
                    "policy" -> policyTitle
                    else -> destinations.find { it.id == page }?.title ?: text.settings
                },
                style = MaterialTheme.typography.titleLarge.let { if (page == "help") it.copy(fontSize = (it.fontSize.value - 1).sp) else it },
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            state = androidx.compose.runtime.key(page) { androidx.compose.foundation.lazy.rememberLazyListState() },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (page == null) {
                item {
                    OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(text.choose("Поиск настроек", "Search settings")) },
                        leadingIcon = { AppIcon("search") })
                }
                val matches = destinations.filter { it.matches(search) }
                if (matches.isEmpty()) item {
                    Text(text.choose("Настройки не найдены", "No matching settings"), modifier = Modifier.padding(vertical = 8.dp))
                }
                items(matches, key = { it.id }) { destination ->
                    SettingsLink(destination) { page = destination.id }
                }
                if (destinations.none { it.title.contains(search, true) || it.description.contains(search, true) }) item {
                    Text(text.choose("Настройки не найдены. Измените поисковый запрос.", "No settings found. Try another search."))
                }
            }

            if (page == "catalog") item {
                SettingsGroup("") {
                    ToggleRow(text.choose("Отслеживать раздачи", "Track giveaways"), state.settings.trackFreeToKeep, model::setTracking)
                    Text(text.choose("Магазины", "Stores"), style = MaterialTheme.typography.titleSmall)
                    listOf("steam", "epic", "gog").forEach { store ->
                        ToggleRow(storeName(store), store in state.selectedStores) { enabled ->
                            model.setStore(store, enabled)
                        }
                    }
                    if (state.selectedStores.isEmpty()) Text(text.noStoresDetail)
                    OutlinedButton(onClick = { page = "country" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(text.choose("Страна · ", "Country · ") + text.country(state.country))
                    }
                    Text(text.choose("Доступность зависит от страны вашего аккаунта магазина.", "Availability depends on your store account's country."), style = MaterialTheme.typography.bodySmall)

                }
            }
            if (page == "background") item {
                SettingsGroup("") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60, 180, 360, 720, 1440).forEach { minutes ->
                            FilterChip(selected = state.settings.intervalMinutes == minutes, onClick = { model.setIntervalMinutes(minutes) },
                                label = { Text(if (minutes < 60) text.choose("$minutes мин", "$minutes min") else text.choose("${minutes / 60} ч", "${minutes / 60} h"), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                modifier = Modifier.width(88.dp).heightIn(min = 48.dp))
                        }
                    }
                    Text(text.choose("Проверка выполняется при подключении к интернету. Android может отложить запуск для экономии заряда.", "Checks need an internet connection. Android may delay them to save battery."), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (page == "notifications") item {
                SettingsGroup("") {
                    ToggleRow(text.choose("Новые раздачи", "New giveaways"), state.notificationsEnabled, notificationChange)
                    ToggleRow(text.choose("Напоминание об окончании", "Expiry reminder"), state.remindersEnabled, model::setReminders)
                    if (state.remindersEnabled) {
                        NumberPreference(text.choose("За сколько часов напомнить", "Reminder lead time in hours"), state.settings.reminderHours, 1..72, text, model::setReminderHours)
                    }
                    Text(text.choose("Напоминание приходит при ближайшей проверке в выбранный период до окончания. Требуется известный срок раздачи.", "A reminder arrives at the next check within the selected period before the known deadline."), style = MaterialTheme.typography.bodySmall)
                    ToggleRow(text.choose("Повторять оповещения после срока хранения", "Allow alerts again after retention"), state.settings.renotifyAfterRetention) {
                        model.setRepeatAlerts(it, state.settings.notifiedRetentionDays)
                    }
                    NumberPreference(text.choose("Хранить отправленные оповещения, дней", "Remember sent alerts, days"), state.settings.notifiedRetentionDays, 1..365, text) {
                        model.setRepeatAlerts(state.settings.renotifyAfterRetention, it)
                    }
                    ToggleRow(text.choose("Тихие часы", "Quiet hours"), state.quietHoursEnabled) {
                        model.setQuietHours(it, state.quietStartMinute, state.quietEndMinute)
                    }
                    if (state.quietHoursEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                pickTime(state.quietStartMinute) {
                                    if (it == state.quietEndMinute) quietError = true
                                    else model.setQuietHours(true, it, state.quietEndMinute)
                                }
                            }) { Text(text.choose("С ", "From ") + clockTime(state.quietStartMinute)) }
                            OutlinedButton(onClick = {
                                pickTime(state.quietEndMinute) {
                                    if (it == state.quietStartMinute) quietError = true
                                    else model.setQuietHours(true, state.quietStartMinute, it)
                                }
                            }) { Text(text.choose("До ", "Until ") + clockTime(state.quietEndMinute)) }
                        }
                        Text(text.choose("Местное время устройства. Актуальные оповещения придут при проверке после тихих часов.", "Uses the device's local time. Eligible notifications arrive at a check after quiet hours."), style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(enabled = notificationsAvailable && !testBusy, onClick = {
                        scope.launch {
                            testBusy = true
                            testResult = null
                            try {
                                testResult = if (model.testNotification()) "sent" else "blocked"
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                testResult = "failed"
                            } finally {
                                testBusy = false
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(text.choose("Проверить уведомления", "Test notification")) }
                    if (!notificationsAvailable) Text(text.choose("Для проверки разрешите уведомления в настройках Android.", "Allow notifications in Android settings to run the test."), style = MaterialTheme.typography.bodySmall)
                    testResult?.let { result ->
                        Text(when (result) {
                            "sent" -> text.choose("Тестовое уведомление отправлено.", "Test notification sent.")
                            "blocked" -> text.choose("Android блокирует тестовое уведомление. Проверьте разрешение и канал уведомлений.", "Android blocked the test notification. Check the permission and notification channel.")
                            else -> text.choose("Не удалось отправить тестовое уведомление.", "Could not send the test notification.")
                        }, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = notificationSettings) { Text(text.systemSettings) }
                }
            }
            if (page == "display") item {
                SettingsGroup("") {
                    Text(text.choose("Язык приложения", "App language"), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to text.choose("Системный", "System"), "ru" to "Русский", "en" to "English").forEach { (code, label) ->
                            FilterChip(selected = state.settings.language == code, onClick = { model.setLanguage(code) }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Text(text.choose("Тема", "Theme"), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to text.choose("Системная", "System"), "light" to text.choose("Светлая", "Light"), "dark" to "OLED").forEach { (key, label) ->
                            FilterChip(selected = state.settings.theme == key, onClick = { model.setTheme(key) },
                                label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    ToggleRow(text.choose("Счётчик активных раздач", "Active giveaway count"), state.settings.badgeEnabled, model::setBadge)
                    SortSelector(state.settings.sortBy, text, model::setSort)
                    TextButton(onClick = model::markAllRead) {
                        Text(text.choose("Отметить все прочитанными", "Mark all as read"))
                    }
                }
            }
            if (page == "history") item {
                SettingsGroup("") {
                    ToggleRow(text.choose("Сохранять историю", "Keep history"), state.settings.historyEnabled) {
                        model.setHistory(it, state.settings.historyRetentionDays)
                    }
                    NumberPreference(text.choose("Хранить историю, дней", "History retention, days"), state.settings.historyRetentionDays, 1..365, text) {
                        model.setHistory(state.settings.historyEnabled, it)
                    }
                    Text(text.choose("При отключении завершённые записи удаляются после следующей проверки. Личные отметки хранятся отдельно.",
                        "When disabled, ended records are removed after the next check. Personal marks are stored separately."), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { confirmClear = "history" }) { Text(text.choose("Очистить историю", "Clear history")) }
                }
            }
            if (page == "marks") {
                item {
                    Text(text.choose("Сохранено отметок · ${state.marks.size}", "Saved marks · ${state.marks.size}"))
                    OutlinedTextField(markQuery, { markQuery = it }, singleLine = true,
                        label = { Text(text.choose("Поиск игры", "Search games")) }, modifier = Modifier.fillMaxWidth())
                    if (state.marks.isNotEmpty()) TextButton(onClick = { confirmClear = "marks" }) {
                        Text(text.choose("Снять все личные отметки", "Clear all personal marks"))
                    }
                }
                items(state.marks.filter { it.title.contains(markQuery, true) || it.gameKey.contains(markQuery, true) }, key = { it.gameKey }) { mark ->
                    PersonalMarkRow(mark, text) { model.restoreMark(mark.gameKey) }
                }
            }
            if (page == "filters") item {
                FilterSettings(FilterPreferences.fromJson(state.settings.filtersJson), text) { model.setFilters(it); page = null }
            }
            if (page == "country") {
                item {
                    OutlinedTextField(countryQuery, { countryQuery = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(text.choose("Поиск страны или кода", "Search name or code")) })
                }
                items(countries.filter { it.contains(countryQuery, true) || text.country(it).contains(countryQuery, true) }, key = { it }) { code ->
                    TextButton(onClick = { model.setCountry(code); countryQuery = ""; page = "catalog" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(text.country(code) + " ($code)" + if (state.country == code) " ✓" else "")
                    }
                }
            }
            if (page == "backup") item { BackupSection(state.language, model::exportBackup, model::importBackup) }
            if (page == "help") item { HelpSettings(text) }
            if (page == "diagnostics") item {
                SettingsGroup("") {
                    ToggleRow(text.choose("Записывать журнал проверок", "Record check log"), logging, model::setLogging)
                    Text(text.choose(
                        "Журнал хранится на устройстве (до 1 МиБ). После выключения накопленный журнал можно сохранить.",
                        "Up to 1 MiB is kept on this device. You can save the log after turning recording off.",
                    ), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = model::checkDiagnostics, enabled = !refreshing && state.settings.trackFreeToKeep && state.selectedStores.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (refreshing) text.refreshing else text.refresh)
                    }
                    OutlinedButton(onClick = {
                        logSaved = null
                        exportLog.launch("Free-Games-Watcher-checks-${java.time.LocalDate.now()}.txt")
                    }, modifier = Modifier.fillMaxWidth()) { Text(text.choose("Сохранить журнал (.txt)", "Save check log (.txt)")) }
                    logSaved?.let { Text(if (it) text.choose("Журнал сохранён.", "Check log saved.") else text.choose("Не удалось сохранить журнал.", "Could not save the log.")) }
                    OutlinedButton(onClick = {
                        reportCopied = runCatching {
                            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                                ClipData.newPlainText("Free Games Watcher diagnostics", buildDiagnosticsReport(state, version, System.currentTimeMillis())),
                            )
                        }.isSuccess
                    }, modifier = Modifier.fillMaxWidth()) { Text(text.choose("Скопировать сводку", "Copy summary")) }
                    reportCopied?.let { copied -> Text(if (copied) text.choose("Отчёт скопирован в буфер обмена.", "Report copied to clipboard.")
                        else text.choose("Не удалось скопировать отчёт.", "Could not copy the report."), style = MaterialTheme.typography.bodySmall) }
                    state.selectedStores.sorted().forEach { store ->
                        SourceDiagnostics(store, state.checks.find { it.store == store }, text)
                    }
                    if (state.selectedStores.isEmpty()) Text(text.noStores)
                }
            }
            if (page == "privacy") item {
                SettingsGroup("") {
                    Text(text.choose(
                        "История, отметки и настройки хранятся на устройстве. Приложение обращается к выбранным магазинам без входа в аккаунт.",
                        "History, claimed status and settings stay on your device. The app contacts selected stores without signing in.",
                    ))
                    Text(text.choose(
                        "Приложение проверяет недельную ленту и каталог Epic, а оценку игроков запрашивает у API рейтингов Epic. При неполном ответе каталога EGData получает IP-адрес, страну и параметры поиска. Если Epic не вернул оценку, EGData получает IP-адрес и идентификатор предложения.",
                        "The app checks the Epic weekly feed and catalog and requests player ratings from Epic’s ratings API. For incomplete catalog results, EGData receives your IP address, country and search parameters. When Epic supplies no rating, EGData receives your IP address and the offer ID.",
                    ), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { page = "policy" }) {
                        Text(policyTitle)
                    }
                }
            }
            if (page == "policy") item { PrivacyPolicy(text) }
            if (page == "about") item {
                SettingsGroup("") {
                    Text("Free Games Watcher · $version", style = MaterialTheme.typography.titleMedium)
                    Text(text.choose("Раздачи игр для ПК со скидкой 100%. Отметка «Уже забрал» устанавливается вручную после получения игры в магазине.",
                        "Limited-time PC game giveaways with 100% discounts. Mark a game as claimed after adding it to your store account."))
                    TextButton(onClick = { uriHandler.openUri("https://github.com/Grim1313/Free-Games-Watcher-Android/releases") }) {
                        Text(text.choose("Версии на GitHub", "Versions on GitHub"))
                    }
                    TextButton(onClick = { uriHandler.openUri("https://fgw.bz/") }) { Text(text.choose("Сайт и браузерное расширение", "Website and browser extension")) }
                    TextButton(onClick = { confirmClear = "settings" }) { Text(text.choose("Сбросить настройки", "Reset settings")) }
                }
            }
            item { Box(Modifier.padding(bottom = 12.dp)) }
        }
    }
    if (confirmClear != null) AlertDialog(
        onDismissRequest = { confirmClear = null },
        text = { Text(when (confirmClear) {
            "history" -> text.choose("Удалить завершённые записи из истории?", "Delete ended records from history?")
            "settings" -> text.choose("Вернуть настройки по умолчанию? Личные отметки и сохранённые игры останутся.", "Restore default settings? Personal marks and saved games will be kept.")
            else -> text.choose("Снять все личные отметки? Игры снова смогут появляться в ленте и уведомлениях.", "Clear all personal marks? Games can appear in the feed and notifications again.")
        }) },
        confirmButton = { TextButton(onClick = {
            when (confirmClear) {
                "history" -> model.clearHistory()
                "settings" -> model.resetSettings()
                else -> model.clearMarks()
            }
            confirmClear = null
        }) { Text(text.choose("Подтвердить", "Confirm")) } },
        dismissButton = { TextButton(onClick = { confirmClear = null }) { Text(text.choose("Отмена", "Cancel")) } },
    )
    if (quietError) {
        AlertDialog(
            onDismissRequest = { quietError = false },
            text = { Text(text.choose("Начало и окончание тихих часов должны различаться.", "Quiet hours must have different start and end times.")) },
            confirmButton = { TextButton(onClick = { quietError = false }) { Text(text.okay) } },
        )
    }
}

@Composable
private fun PrivacyPolicy(text: UiText) {
    val resources = LocalResources.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val policy = remember(resources, text.language, linkColor, uriHandler, context) {
        val resource = if (text.language == "en") bz.fgw.android.R.raw.privacy_en else bz.fgw.android.R.raw.privacy_ru
        val html = resources.openRawResource(resource).bufferedReader(Charsets.UTF_8).use { it.readText() }
        AnnotatedString.fromHtml(
            htmlString = html,
            linkStyles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            linkInteractionListener = { link ->
                if (link is LinkAnnotation.Url) {
                    try {
                        uriHandler.openUri(link.url)
                    } catch (_: IllegalArgumentException) {
                        val message = text.choose("Нет приложения для открытия ссылки", "No app can open this link")
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }
    Text(policy)
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
internal fun ToggleRow(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = value, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = null)
    }
}

@Composable
private fun SourceDiagnostics(store: String, check: CheckStatus?, text: UiText) {
    var expanded by rememberSaveable(store) { mutableStateOf(false) }
    val details = listOfNotNull(
        check?.error?.takeUnless { it == "failed" || it == "partial" },
        check?.details?.takeIf { it.isNotBlank() },
    ).joinToString("\n")
    val disclosure = if (details.isEmpty()) Modifier else Modifier.clickable(
        role = Role.Button,
        onClickLabel = if (expanded) text.choose("Скрыть подробности", "Hide details") else text.choose("Технические подробности", "Technical details"),
    ) { expanded = !expanded }
    Column {
        Row(Modifier.fillMaxWidth().then(disclosure).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(storeName(store), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (check != null) Text(when {
                        check.error == "partial" || !check.complete && check.error == null -> text.choose("Неполные данные", "Partial data")
                        check.error != null -> text.choose("Ошибка", "Error")
                        else -> text.choose("Обновлено", "Updated")
                    }, style = MaterialTheme.typography.bodySmall)
                }
                val summary = if (check == null) text.firstCheck else listOfNotNull(
                    check.lastSuccess?.let(text::lastSuccess),
                    text.choose("${check.requestCount} запр.", if (check.requestCount == 1) "1 request" else "${check.requestCount} requests"),
                ).joinToString(" · ")
                Text(summary, style = MaterialTheme.typography.bodySmall)
            }
            if (details.isNotEmpty()) AppIcon("chevron", Modifier.size(16.dp).rotate(if (expanded) 90f else 0f))
        }
        check?.retryAt?.let { Text(text.choose("Повтор после ${text.time(it)}", "Retry after ${text.time(it)}"), style = MaterialTheme.typography.bodySmall) }
        if (expanded && details.isNotEmpty()) Text(details, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
    }
}


private fun clockTime(minute: Int) = "%02d:%02d".format(Locale.ROOT, minute / 60, minute % 60)

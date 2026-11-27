package com.sarqyt.web.admin

import androidx.compose.runtime.*
import com.sarqyt.api.*
import com.sarqyt.web.partner.PS
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.*

@Composable
fun AdminPushScreen(store: AdminStore) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var audience by remember { mutableStateOf(PushAudience.CUSTOMERS) }
    LaunchedEffect(Unit) { while (true) { store.loadPushes(); delay(5_000) } }
    Section {
        H1({ classes(PS.h1) }) { Text("Уведомления") }
        P({ classes(PS.sub) }) { Text("Сообщение придёт на устройства, где выполнен вход и разрешены уведомления. Время отправки — сразу после подтверждения.") }
        if (store.pushes?.enabled == false) P { Text("Firebase не настроен: отправка недоступна.") }
        Div({ classes(PS.card, PS.cardTight) }) {
            FormLabel("Кому отправить")
            PushAudience.entries.forEach { option ->
                Button({
                    classes(PS.btn, if (audience == option) PS.btnPrimary else PS.btnGhost)
                    if (store.pushBusy) attr("disabled", "")
                    onClick { audience = option; store.clearPushPreview() }
                }) { Text(option.label()) }
            }
            FormField("Заголовок · до 100 символов", title) { title = it; store.clearPushPreview() }
            FormLabel("Сообщение · до 1000 символов")
            TextArea(value = body, attrs = {
                classes(AS.search); style { property("width", "100%") }; attr("aria-label", "Сообщение"); attr("maxlength", "1000"); attr("rows", "4")
                if (store.pushBusy) attr("disabled", "")
                onInput { body = it.value; store.clearPushPreview() }
            })
            Button({
                classes(PS.btn, PS.btnPrimary)
                if (store.pushBusy || title.isBlank() || title.trim().length > 100 || body.isBlank() || body.trim().length > 1000) attr("disabled", "")
                onClick { store.previewPush(PushCampaignRequest(title, body, audience)) }
            }) { Text(if (store.pushBusy) "Подождите…" else "Предварительный просмотр") }
        }
        store.pushPreview?.let { draft ->
            Div({ classes(PS.card, PS.cardTight) }) {
                H2 { Text("Проверьте перед отправкой") }
                P { Text("${draft.audience.label()} · устройств: ${draft.devices}") }
                H3 { Text(draft.title) }
                P { Text(draft.body) }
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    if (store.pushBusy || draft.devices == 0 || store.pushes?.enabled != true || draft.title != title.trim() || draft.body != body.trim() || draft.audience != audience) attr("disabled", "")
                    onClick { store.sendPush(draft.id) }
                }) { Text("Отправить на ${draft.devices} устройств") }
                Button({ classes(PS.btn, PS.btnGhost); onClick { store.clearPushPreview() } }) { Text("Отмена") }
            }
        }
        H2 { Text("История рассылок") }
        P({ classes(PS.sub) }) { Text("«Принято Firebase» означает приём сообщения сервисом, а не подтверждение показа или прочтения. Прерванные рассылки автоматически не повторяются.") }
        store.pushes?.campaigns?.forEach { campaign ->
            Div({ classes(PS.card, PS.cardTight) }) {
                H3 { Text(campaign.title) }
                P { Text(campaign.body) }
                P { Text("${campaign.createdAt} · ${campaign.audience.label()} · ${campaign.status.label()}") }
                P { Text("Устройств: ${campaign.devices} · принято Firebase: ${campaign.accepted} · ошибок: ${campaign.failed} · отписались: ${campaign.skipped}") }
            }
        }
    }
}
private fun PushAudience.label() = when (this) {
    PushAudience.CUSTOMERS -> "Покупатели"
    PushAudience.PARTNERS -> "Партнёры"
    PushAudience.ALL -> "Все"
}
private fun PushCampaignStatus.label() = when (this) {
    PushCampaignStatus.DRAFT -> "Предпросмотр, не отправлено"
    PushCampaignStatus.QUEUED -> "В очереди"
    PushCampaignStatus.RUNNING -> "Отправляется"
    PushCampaignStatus.COMPLETED -> "Завершено"
    PushCampaignStatus.INTERRUPTED -> "Прервано, часть результатов неизвестна"
}

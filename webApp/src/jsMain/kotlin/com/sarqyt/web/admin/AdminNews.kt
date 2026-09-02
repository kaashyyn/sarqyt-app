package com.sarqyt.web.admin

import androidx.compose.runtime.*
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.web.i18n.t
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.*

@Composable
fun AdminNewsScreen(store: AdminStore) {
    var id by remember { mutableStateOf("") }
    var badge by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var published by remember { mutableStateOf(true) }
    Div {
        H1 { Text(t("Новости приложения", "Қосымша жаңалықтары", "App news")) }
        P { Text(t("Пишите здесь — после сохранения новость появится в приложении без обновления кода.", "Мұнда жазыңыз — сақтау соң жаңалық кодсыз қосымшада көрінеді.", "Write here — after saving, the news appears in the app without a code update.")) }
        Input(InputType.Text) { attr("placeholder", "id например spring-update"); value(id); onInput { id = it.value } }
        Input(InputType.Text) { attr("placeholder", "Метка"); value(badge); onInput { badge = it.value } }
        Input(InputType.Text) { attr("placeholder", "Заголовок"); value(title); onInput { title = it.value } }
        TextArea(body) { attr("placeholder", "Текст новости"); onInput { body = it.value } }
        Label { Input(InputType.Checkbox) { checked(published); onChange { published = it.value } }; Text(" Опубликовано") }
        Button(attrs = { onClick { if (id.isNotBlank() && title.isNotBlank()) store.saveNews(NewsUpsertRequest(id, badge, title, body, published = published)) } }) { Text("Сохранить") }
        store.news.forEach { item ->
            Div {
                H3 { Text(item.title) }; P { Text(item.body) }
                Button(attrs = { onClick { store.deleteNews(item.id) } }) { Text("Удалить") }
            }
        }
    }
}

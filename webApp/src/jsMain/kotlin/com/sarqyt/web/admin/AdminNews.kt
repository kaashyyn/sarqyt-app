package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminNewsItem
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea
import kotlin.js.Date

/**
 * «Новости Sarqyt» — лента на главной приложения.
 *
 * Покупатели видят пост при следующем открытии главной, обновлять
 * приложение не нужно. Пост без картинки приложение рисует с котом.
 */
@Composable
fun AdminNewsScreen(store: AdminStore) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var image by remember { mutableStateOf("") }
    var published by remember { mutableStateOf(true) }

    val imageOk = image.isBlank() || image.trim().startsWith("https://")
    val ready = title.isNotBlank() && title.trim().length <= 120 && body.trim().length <= 600 && imageOk && !store.newsSaving

    fun reset() {
        editingId = null; title = ""; body = ""; image = ""; published = true
    }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Новости Sarqyt", "Sarqyt жаңалықтары", "Sarqyt news")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Лента на главной приложения, свежие сверху. Покупатели видят пост при следующем открытии главной.",
                    "Қосымшаның басты бетіндегі лента, жаңалары жоғарыда. Сатып алушылар постты басты бетті келесі ашқанда көреді.",
                    "The feed on the app home screen, newest first. Customers see a post the next time they open the home screen.",
                ),
            )
        }

        Div({ classes(PS.card, PS.cardTight); style { property("margin-bottom", "14px") } }) {
            Div({ classes(PS.rowTitle) }) {
                Text(if (editingId == null) t("Новый пост", "Жаңа пост", "New post") else t("Правка поста", "Постты өңдеу", "Edit post"))
            }
            FormField(t("Заголовок · до 120 символов", "Тақырып · 120 таңбаға дейін", "Title · up to 120 characters"), title) { title = it }
            FormLabel(t("Текст · до 600 символов", "Мәтін · 600 таңбаға дейін", "Text · up to 600 characters"))
            TextArea(value = body, attrs = {
                classes(AS.search); style { property("width", "100%") }
                attr("maxlength", "600"); attr("rows", "4")
                attr("aria-label", t("Текст", "Мәтін", "Text"))
                onInput { body = it.value }
            })
            FormField(
                t("Ссылка на картинку https:// · необязательно", "Сурет сілтемесі https:// · міндетті емес", "Image link https:// · optional"),
                image,
            ) { image = it }
            P({ style { property("margin-top", "6px"); property("font-size", "13px"); property("opacity", "0.7") } }) {
                Text(
                    if (!imageOk) t("Ссылка должна начинаться с https://", "Сілтеме https:// басталуы керек", "The link must start with https://")
                    else t("Пусто — в приложении будет кот с галочкой.", "Бос болса — қосымшада мысық болады.", "Leave empty and the app shows the cat."),
                )
            }
            Div({ style { property("margin-top", "12px") } }) {
                Input(InputType.Checkbox) {
                    checked(published)
                    onChange { published = it.value }
                }
                Span({ style { property("margin-left", "8px") } }) {
                    Text(
                        if (published) t("Показывать покупателям", "Сатып алушыларға көрсету", "Show to customers")
                        else t("Скрыто: пост сохранится, но его не увидят", "Жасырын: пост сақталады, бірақ көрінбейді", "Hidden: saved but not shown"),
                    )
                }
            }
            Div({ style { property("margin-top", "12px") } }) {
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    if (!ready) attr("disabled", "")
                    onClick {
                        val id = editingId ?: "post-" + Date.now().toLong().toString(36)
                        store.saveNews(
                            NewsUpsertRequest(id = id, title = title.trim(), body = body.trim(), imageUrl = image.trim(), published = published),
                        ) { reset() }
                    }
                }) {
                    Text(
                        when {
                            store.newsSaving -> t("Сохраняем…", "Сақталуда…", "Saving…")
                            editingId != null -> t("Сохранить", "Сақтау", "Save")
                            else -> t("Опубликовать", "Жариялау", "Publish")
                        },
                    )
                }
                if (editingId != null) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        style { property("margin-left", "8px") }
                        onClick { reset() }
                    }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
                }
            }
        }

        if (store.news.isEmpty()) {
            Div({ classes(PS.card, PS.cardTight) }) {
                Div({ classes(PS.rowSub) }) {
                    Text(t("Постов нет — блок «Новости Sarqyt» в приложении не показывается.", "Пост жоқ — қосымшада блок көрсетілмейді.", "No posts — the app hides the news block."))
                }
            }
        } else {
            store.news.forEach { item ->
                NewsRow(store, item, onEdit = {
                    editingId = item.post.id; title = item.post.title; body = item.post.body
                    image = item.post.imageUrl; published = item.published
                })
            }
        }
    }
}

@Composable
private fun NewsRow(store: AdminStore, item: AdminNewsItem, onEdit: () -> Unit) {
    val post = item.post
    Div({ classes(PS.card, PS.cardTight); style { property("margin-bottom", "10px") } }) {
        Div({ classes(PS.rowTitle) }) { Text(post.title) }
        Div({ classes(PS.rowSub) }) {
            Text(
                Date(post.publishedAt * 1000.0).toLocaleDateString("ru-RU") + " · " +
                    if (item.published) t("показывается", "көрсетіледі", "visible") else t("скрыт", "жасырын", "hidden"),
            )
        }
        if (post.body.isNotBlank()) {
            P({ style { property("margin", "8px 0 0"); property("font-size", "14px") } }) { Text(post.body) }
        }
        Div({ style { property("margin-top", "10px") } }) {
            Button({ classes(PS.btn, PS.btnGhost); onClick { onEdit() } }) { Text(t("Изменить", "Өзгерту", "Edit")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-left", "8px") }
                onClick {
                    store.saveNews(NewsUpsertRequest(post.id, post.title, post.body, post.imageUrl, published = !item.published))
                }
            }) { Text(if (item.published) t("Скрыть", "Жасыру", "Hide") else t("Показать", "Көрсету", "Show")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-left", "8px") }
                onClick { store.deleteNews(post.id) }
            }) { Text(t("Удалить", "Жою", "Delete")) }
        }
    }
}

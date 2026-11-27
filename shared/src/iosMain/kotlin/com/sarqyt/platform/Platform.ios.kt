package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDefaults
import platform.Foundation.writeToFile
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.darwin.NSObject
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.memcpy
import okio.FileSystem
import okio.Path.Companion.toPath

actual fun openUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    // openURL(url:) без options устарел с iOS 10 и на свежих системах
    // молча ничего не делает: нажатие на ссылку выглядело как мёртвая
    // кнопка. Современный вызов — с options и completionHandler.
    UIApplication.sharedApplication.openURL(nsUrl, options = mapOf<Any?, Any>(), completionHandler = null)
}

actual fun openMap(lat: Double, lng: Double, label: String) {
    // Сначала 2ГИС: в Казахстане ходят по нему, а не по Apple Maps —
    // у него подробнее подъезды, входы и вывески. Выбора карт iOS не
    // даёт, поэтому решаем за человека, но только если 2ГИС у него
    // действительно стоит.
    //
    // Долгота в ссылке идёт первой — так устроены адреса 2ГИС
    // (см. MapLink в :core, где ссылки оттуда же и разбираются).
    val dgis = NSURL.URLWithString("dgis://2gis.ru/geo/$lng,$lat")
    val app = UIApplication.sharedApplication
    if (dgis != null && app.canOpenURL(dgis)) {
        app.openURL(dgis, options = mapOf<Any?, Any>(), completionHandler = null)
        return
    }
    // Apple Maps есть на каждом iPhone, и ссылка maps.apple.com
    // открывается прямо в ней, минуя браузер.
    openUrl("https://maps.apple.com/?ll=$lat,$lng&q=${label.urlEncoded()}")
}

@OptIn(ExperimentalForeignApi::class)
actual fun dataStoreFilePath(): String {
    // Documents-каталог песочницы приложения: переживает перезапуск,
    // но не попадает в бэкап iCloud как кэш.
    val documents = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null
    )
    return requireNotNull(documents?.path) { "Не удалось определить Documents-каталог" } +
        "/sarqyt.preferences_pb"
}

actual fun nowEpochSeconds(): Long = NSDate().timeIntervalSince1970.toLong()

private fun avatarPath() = (dataStoreFilePath().substringBeforeLast('/') + "/avatar.img").toPath()

actual fun saveAvatar(bytes: ByteArray?) {
    if (bytes == null) FileSystem.SYSTEM.delete(avatarPath(), mustExist = false)
    else FileSystem.SYSTEM.write(avatarPath()) { write(bytes) }
}

actual fun loadAvatar(): ByteArray? =
    avatarPath().takeIf { FileSystem.SYSTEM.exists(it) }?.let { path -> FileSystem.SYSTEM.read(path) { readByteArray() } }

private fun topController(): platform.UIKit.UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
}

private class PhotoDelegate(
    private val result: (ByteArray, String) -> Unit,
    private val error: (String) -> Unit,
) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        val data = image?.let { UIImageJPEGRepresentation(it, .86) }
        picker.dismissViewControllerAnimated(true, completion = null)
        if (data == null) error("Не удалось прочитать фотографию")
        else result(data.toByteArray(), "image/jpeg")
        photoDelegate = null
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true, completion = null)
        photoDelegate = null
    }
}

private var photoDelegate: PhotoDelegate? = null

actual fun pickPhoto(onResult: (ByteArray, String) -> Unit, onError: (String) -> Unit) {
    val controller = topController() ?: return onError("Выбор фото пока недоступен")
    val picker = UIImagePickerController()
    photoDelegate = PhotoDelegate(onResult, onError)
    picker.delegate = photoDelegate
    controller.presentViewController(picker, animated = true, completion = null)
}

@OptIn(ExperimentalForeignApi::class)
actual fun shareFile(bytes: ByteArray, fileName: String, mimeType: String) {
    val path = NSTemporaryDirectory() + fileName
    runCatching { FileSystem.SYSTEM.write(path.toPath()) { write(bytes) } }.getOrElse { return }
    val controller = topController() ?: return
    val share = UIActivityViewController(listOf(NSURL.fileURLWithPath(path)), null)
    // iPad requires an anchor for its share popover; without it presentation throws an exception.
    share.popoverPresentationController?.let { popover ->
        popover.sourceView = controller.view
        popover.sourceRect = controller.view.bounds
        popover.permittedArrowDirections = 0uL
    }
    controller.presentViewController(share, animated = true, completion = null)
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun shareText(text: String) {
    val controller = topController() ?: return
    val share = UIActivityViewController(listOf(text), null)
    share.popoverPresentationController?.let { popover ->
        popover.sourceView = controller.view
        popover.sourceRect = controller.view.bounds
        popover.permittedArrowDirections = 0uL
    }
    controller.presentViewController(share, animated = true, completion = null)
}

actual fun loadPartnerLanguage(): String = NSUserDefaults.standardUserDefaults.stringForKey("partner.language") ?: "RU"

actual fun savePartnerLanguage(value: String) {
    NSUserDefaults.standardUserDefaults.setObject(value, forKey = "partner.language")
}

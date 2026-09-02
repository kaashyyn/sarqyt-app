package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UILabel
import platform.UIKit.NSTextAlignmentCenter
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * Экран сканирования: превью камеры во весь экран, распознавание отдаёт
 * сама система (`AVCaptureMetadataOutput`), поэтому декодера в проекте
 * держать не нужно — на iOS он встроен.
 */
@OptIn(ExperimentalForeignApi::class)
private class QrScanController(
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit,
) : UIViewController(nibName = null, bundle = null), AVCaptureMetadataOutputObjectsDelegateProtocol {

    private val session = AVCaptureSession()
    private var preview: AVCaptureVideoPreviewLayer? = null

    // Камера успевает отдать один и тот же код несколько раз за секунду,
    // а закрыть заказ можно только однажды: без этого флага сервер получал
    // бы пачку запросов, и второй возвращал бы «заказ уже выдан».
    private var handled = false

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.blackColor

        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        if (device == null) {
            fail("Камера недоступна на этом устройстве")
            return
        }
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, null)
        if (input == null || !session.canAddInput(input)) {
            fail("Не удалось включить камеру")
            return
        }
        session.sessionPreset = AVCaptureSessionPresetHigh
        session.addInput(input)

        val output = AVCaptureMetadataOutput()
        if (!session.canAddOutput(output)) {
            fail("Не удалось включить сканирование")
            return
        }
        session.addOutput(output)
        // Делегат на главной очереди: результат сразу уходит в UI,
        // а перескакивать между потоками ради одной строки незачем.
        output.setMetadataObjectsDelegate(this, dispatch_get_main_queue())
        // Типы задаются только после addOutput — до этого список пуст,
        // и присвоение QR молча не срабатывает.
        output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)

        val layer = AVCaptureVideoPreviewLayer(session = session)
        layer.videoGravity = AVLayerVideoGravityResizeAspectFill
        layer.setFrame(view.bounds)
        view.layer.addSublayer(layer)
        preview = layer

        addOverlay()

        // startRunning блокирует поток на десятые доли секунды: на главном
        // это заметная задержка при открытии экрана.
        dispatch_async(dispatch_get_global_queue(0, 0u)) { session.startRunning() }
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        // Слой не участвует в автолейауте, и без этого превью остаётся
        // размером с экран на момент создания — при повороте оно съезжает.
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        preview?.setFrame(view.bounds)
        CATransaction.commit()
    }

    private fun addOverlay() {
        val width = view.bounds.useContents { size.width }
        val height = view.bounds.useContents { size.height }

        val hint = UILabel()
        hint.text = "Наведите камеру на QR заведения"
        hint.textColor = UIColor.whiteColor
        hint.textAlignment = NSTextAlignmentCenter
        hint.numberOfLines = 2
        hint.setFrame(CGRectMake(20.0, 80.0, width - 40.0, 60.0))
        view.addSubview(hint)

        val close = UIButton.buttonWithType(UIButtonTypeSystem)
        close.setTitle("Закрыть", forState = UIControlStateNormal)
        close.setTitleColor(UIColor.whiteColor, forState = UIControlStateNormal)
        close.setFrame(CGRectMake(20.0, height - 90.0, width - 40.0, 50.0))
        close.addTarget(this, NSSelectorFromString("closeTapped"), UIControlEventTouchUpInside)
        view.addSubview(close)
    }

    @ObjCAction
    fun closeTapped() {
        stop()
        dismissViewControllerAnimated(true, completion = null)
    }

    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection,
    ) {
        if (handled) return
        val value = didOutputMetadataObjects
            .filterIsInstance<AVMetadataMachineReadableCodeObject>()
            .firstNotNullOfOrNull { it.stringValue }
            ?: return
        handled = true
        stop()
        dismissViewControllerAnimated(true) { onResult(value) }
    }

    private fun fail(message: String) {
        handled = true
        stop()
        dismissViewControllerAnimated(true) { onError(message) }
    }

    private fun stop() {
        if (session.isRunning()) dispatch_async(dispatch_get_global_queue(0, 0u)) { session.stopRunning() }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun scanQrCode(onResult: (String) -> Unit, onError: (String) -> Unit) {
    val host = UIApplication.sharedApplication.keyWindow?.rootViewController
        ?: return onError("Сканер пока недоступен")

    fun present() {
        val controller = QrScanController(onResult, onError)
        controller.modalPresentationStyle = UIModalPresentationFullScreen
        host.presentViewController(controller, animated = true, completion = null)
    }

    // Разрешение спрашивается по нажатию кнопки, а не на запуске
    // приложения: камера нужна ровно один раз — на выдаче заказа.
    when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
        AVAuthorizationStatusAuthorized -> present()
        AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
            dispatch_async(dispatch_get_main_queue()) {
                if (granted) present() else onError("Разрешите доступ к камере в настройках, чтобы отсканировать код")
            }
        }
        else -> onError("Разрешите доступ к камере в настройках, чтобы отсканировать код")
    }
}

actual fun qrScannerAvailable(): Boolean = true

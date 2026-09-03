import AppKit

struct Card {
    let source: String
    let output: String
    let headline: String
}

func image(_ path: String) -> NSImage {
    guard let value = NSImage(contentsOfFile: path) else {
        fatalError("Cannot load \(path)")
    }
    return value
}

func aspectFill(_ source: NSImage, in rect: NSRect) {
    let ratio = max(rect.width / source.size.width, rect.height / source.size.height)
    let size = NSSize(width: source.size.width * ratio, height: source.size.height * ratio)
    let target = NSRect(
        x: rect.midX - size.width / 2,
        y: rect.midY - size.height / 2,
        width: size.width,
        height: size.height
    )
    source.draw(in: target, from: .zero, operation: .sourceOver, fraction: 1)
}

func render(card: Card, canvas: NSSize, screenWidth: CGFloat, screenTop: CGFloat, iconSize: CGFloat, titleTop: CGFloat) {
    let background = image(CommandLine.arguments[1])
    let appIcon = image(CommandLine.arguments[2])
    let screenshot = image(card.source)
    let result = NSImage(size: canvas)

    result.lockFocus()
    NSGraphicsContext.current?.imageInterpolation = .high
    aspectFill(background, in: NSRect(origin: .zero, size: canvas))

    let iconRect = NSRect(x: (canvas.width - iconSize) / 2, y: canvas.height - iconSize - 68, width: iconSize, height: iconSize)
    let iconPath = NSBezierPath(roundedRect: iconRect, xRadius: iconSize * 0.22, yRadius: iconSize * 0.22)
    NSGraphicsContext.current?.saveGraphicsState()
    iconPath.addClip()
    appIcon.draw(in: iconRect)
    NSGraphicsContext.current?.restoreGraphicsState()

    let paragraph = NSMutableParagraphStyle()
    paragraph.alignment = .center
    paragraph.lineSpacing = 2
    let fontSize = canvas.width < 1500 ? 72.0 : 92.0
    let titleHeight = canvas.width < 1500 ? 190.0 : 230.0
    let titleRect = NSRect(x: 55, y: canvas.height - titleTop - titleHeight, width: canvas.width - 110, height: titleHeight)
    (card.headline as NSString).draw(
        in: titleRect,
        withAttributes: [
            .font: NSFont.systemFont(ofSize: fontSize, weight: .heavy),
            .foregroundColor: NSColor.white,
            .paragraphStyle: paragraph,
        ]
    )

    let scale = screenWidth / screenshot.size.width
    let screenHeight = screenshot.size.height * scale
    let screenRect = NSRect(
        x: (canvas.width - screenWidth) / 2,
        y: canvas.height - screenTop - screenHeight,
        width: screenWidth,
        height: screenHeight
    )
    let border = max(18.0, canvas.width * 0.014)
    let frameRect = screenRect.insetBy(dx: -border, dy: -border)
    let frameRadius = canvas.width < 1500 ? 78.0 : 62.0
    NSColor.black.withAlphaComponent(0.92).setFill()
    NSBezierPath(roundedRect: frameRect, xRadius: frameRadius, yRadius: frameRadius).fill()

    let screenPath = NSBezierPath(roundedRect: screenRect, xRadius: frameRadius - border, yRadius: frameRadius - border)
    NSGraphicsContext.current?.saveGraphicsState()
    screenPath.addClip()
    screenshot.draw(in: screenRect, from: .zero, operation: .sourceOver, fraction: 1)
    NSGraphicsContext.current?.restoreGraphicsState()

    result.unlockFocus()

    guard let tiff = result.tiffRepresentation,
          let bitmap = NSBitmapImageRep(data: tiff),
          let jpeg = bitmap.representation(using: .jpeg, properties: [.compressionFactor: 0.96]) else {
        fatalError("Cannot encode \(card.output)")
    }
    try! jpeg.write(to: URL(fileURLWithPath: card.output))

    // NSImage renders in Retina backing pixels on modern macOS. Normalize the
    // exported JPEG to the exact App Store pixel dimensions requested above.
    let resize = Process()
    resize.executableURL = URL(fileURLWithPath: "/usr/bin/sips")
    resize.arguments = ["-z", String(Int(canvas.height)), String(Int(canvas.width)), card.output]
    resize.standardOutput = FileHandle.nullDevice
    try! resize.run()
    resize.waitUntilExit()
    precondition(resize.terminationStatus == 0, "Cannot resize \(card.output)")
}

let root = FileManager.default.currentDirectoryPath
let copy = [
    ("01-today", "Управляй заказами\nв одном месте"),
    ("02-boxes", "Создавай боксы\nза пару минут"),
    ("03-orders", "Все заказы\nвсегда под рукой"),
    ("04-reviews", "Отзывы гостей\nпомогают расти"),
]

for (name, headline) in copy {
    render(
        card: Card(
            source: "\(root)/store/partner-screenshots/ios-iphone-6.9/\(name).png",
            output: "\(root)/store/partner-screenshots/ios-app-store/iphone-6.9/\(name).jpg",
            headline: headline
        ),
        canvas: NSSize(width: 1320, height: 2868),
        screenWidth: 1060,
        screenTop: 668,
        iconSize: 164,
        titleTop: 290
    )
    render(
        card: Card(
            source: "\(root)/store/partner-screenshots/ios/\(name).png",
            output: "\(root)/store/partner-screenshots/ios-app-store/iphone-6.3/\(name).jpg",
            headline: headline
        ),
        canvas: NSSize(width: 1206, height: 2622),
        screenWidth: 970,
        screenTop: 610,
        iconSize: 150,
        titleTop: 265
    )
    render(
        card: Card(
            source: "\(root)/store/partner-screenshots/ios-ipad-13/\(name).png",
            output: "\(root)/store/partner-screenshots/ios-app-store/ipad-13/\(name).jpg",
            headline: headline
        ),
        canvas: NSSize(width: 2064, height: 2752),
        screenWidth: 1690,
        screenTop: 640,
        iconSize: 164,
        titleTop: 275
    )
}

func renderPlayFeature() {
    let background = image(CommandLine.arguments[1])
    let appIcon = image(CommandLine.arguments[2])
    let canvas = NSSize(width: 1024, height: 500)
    let result = NSImage(size: canvas)
    result.lockFocus()
    NSGraphicsContext.current?.imageInterpolation = .high
    aspectFill(background, in: NSRect(origin: .zero, size: canvas))

    let iconRect = NSRect(x: 82, y: 142, width: 216, height: 216)
    let iconPath = NSBezierPath(roundedRect: iconRect, xRadius: 48, yRadius: 48)
    NSGraphicsContext.current?.saveGraphicsState()
    iconPath.addClip()
    appIcon.draw(in: iconRect)
    NSGraphicsContext.current?.restoreGraphicsState()

    let paragraph = NSMutableParagraphStyle()
    paragraph.alignment = .left
    ("Sarqyt Partner" as NSString).draw(
        in: NSRect(x: 350, y: 244, width: 620, height: 90),
        withAttributes: [
            .font: NSFont.systemFont(ofSize: 66, weight: .heavy),
            .foregroundColor: NSColor.white,
            .paragraphStyle: paragraph,
        ]
    )
    ("Всё для заведения — в одном кабинете" as NSString).draw(
        in: NSRect(x: 354, y: 172, width: 600, height: 58),
        withAttributes: [
            .font: NSFont.systemFont(ofSize: 29, weight: .semibold),
            .foregroundColor: NSColor.white.withAlphaComponent(0.86),
            .paragraphStyle: paragraph,
        ]
    )
    result.unlockFocus()

    let output = "\(root)/store/partner-play/feature-1024x500.jpg"
    let tiff = result.tiffRepresentation!
    let bitmap = NSBitmapImageRep(data: tiff)!
    let jpeg = bitmap.representation(using: .jpeg, properties: [.compressionFactor: 0.96])!
    try! jpeg.write(to: URL(fileURLWithPath: output))
    let resize = Process()
    resize.executableURL = URL(fileURLWithPath: "/usr/bin/sips")
    resize.arguments = ["-z", "500", "1024", output]
    resize.standardOutput = FileHandle.nullDevice
    try! resize.run()
    resize.waitUntilExit()
}

renderPlayFeature()

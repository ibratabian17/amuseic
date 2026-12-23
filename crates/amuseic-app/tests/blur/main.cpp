#include <QGuiApplication>
#include <QImage>
#include <QQmlComponent>
#include <QQmlEngine>
#include <QQuickItem>
#include <QQuickRenderControl>
#include <QQuickRenderTarget>
#include <QQuickWindow>
#include <rhi/qrhi.h>

#include <cstdio>
#include <cstdlib>
#include <memory>

extern "C" void youly_register_rhi_qml_types();

namespace {

constexpr int kFrames = 16;
constexpr int kSetupFailed = 2;

int fail(const QString &why) {
    std::fprintf(stderr, "%s\n", qPrintable(why));
    return kSetupFailed;
}

// Last dark row in a column: the bottom edge of the black page content.
int darkEdge(const QImage &frame, int x) {
    for (int y = frame.height() - 1; y >= 0; --y) {
        if (qRed(frame.pixel(x, y)) < 128) return y;
    }
    return -1;
}

}

// Renders scene.qml frame by frame. Exits 1 when the blurred edge trails the sharp one.
int main(int argc, char **argv) {
    QQuickWindow::setGraphicsApi(QSGRendererInterface::Metal);
    QGuiApplication app(argc, argv);
    if (argc != 2) return fail(QStringLiteral("usage: blur_sync <scene.qml>"));
    youly_register_rhi_qml_types();

    QQuickRenderControl control;
    QQuickWindow window(&control);
    QQmlEngine engine;
    QQmlComponent component(&engine, QUrl::fromLocalFile(QString::fromLocal8Bit(argv[1])));
    std::unique_ptr<QObject> object(component.create());
    auto *root = qobject_cast<QQuickItem *>(object.get());
    if (!root) return fail(component.errorString());

    const QSize size(int(root->width()), int(root->height()));
    root->setParentItem(window.contentItem());
    window.setGeometry(QRect(QPoint(0, 0), size));
    // GlassBackdrop captures only in a visible window, so show one nobody can see or click.
    window.setFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowTransparentForInput
        | Qt::WindowDoesNotAcceptFocus);
    window.setOpacity(0);
    window.show();
    if (!control.initialize()) return fail(QStringLiteral("no Metal device"));

    QRhi *rhi = window.rhi();
    std::unique_ptr<QRhiTexture> color(rhi->newTexture(QRhiTexture::RGBA8, size, 1,
        QRhiTexture::RenderTarget | QRhiTexture::UsedAsTransferSource));
    std::unique_ptr<QRhiRenderBuffer> depth(rhi->newRenderBuffer(QRhiRenderBuffer::DepthStencil, size));
    if (!color->create() || !depth->create()) return fail(QStringLiteral("cannot create render buffers"));
    QRhiTextureRenderTargetDescription description{QRhiColorAttachment(color.get())};
    description.setDepthStencilBuffer(depth.get());
    std::unique_ptr<QRhiTextureRenderTarget> target(rhi->newTextureRenderTarget(description));
    std::unique_ptr<QRhiRenderPassDescriptor> pass(target->newCompatibleRenderPassDescriptor());
    target->setRenderPassDescriptor(pass.get());
    if (!target->create()) return fail(QStringLiteral("cannot create render target"));
    window.setRenderTarget(QQuickRenderTarget::fromRhiRenderTarget(target.get()));

    int late = 0;
    for (int i = 0; i < kFrames; ++i) {
        const int edgeY = 100 + (i * 37 % 11) * 20;
        root->setProperty("edgeY", edgeY);
        app.processEvents();
        // The render loops send this every frame; a render control does not.
        emit window.afterAnimating();
        control.polishItems();
        control.beginFrame();
        control.sync();
        control.render();
        QRhiReadbackResult pixels;
        QRhiResourceUpdateBatch *readback = rhi->nextResourceUpdateBatch();
        readback->readBackTexture(QRhiReadbackDescription(color.get()), &pixels);
        control.commandBuffer()->resourceUpdate(readback);
        control.endFrame();

        const QImage frame(reinterpret_cast<const uchar *>(pixels.data.constData()),
            size.width(), size.height(), QImage::Format_RGBA8888);
        const int sharp = darkEdge(frame, 150);
        const int blurred = darkEdge(frame, 350);
        if (std::abs(sharp - (edgeY - 1)) > 1) return fail(QStringLiteral("page not drawn at %1: %2").arg(edgeY).arg(sharp));
        if (std::abs(sharp - blurred) > 6) {
            ++late;
            std::fprintf(stderr, "frame %d: page edge %d, blurred edge %d\n", i, sharp, blurred);
        }
    }
    return late ? 1 : 0;
}

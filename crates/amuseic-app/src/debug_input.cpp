// Synthetic input and screen capture for the opt-in debug channel.
// Every function here runs on the GUI thread: the Rust debug server queues the
// call onto the Qt event loop, so it is safe to touch windows and items.

#include <QCoreApplication>
#include <QDir>
#include <QFileInfo>
#include <QGuiApplication>
#include <QImage>
#include <QKeyCombination>
#include <QKeyEvent>
#include <QKeySequence>
#include <QMetaObject>
#include <QMouseEvent>
#include <QPointF>
#include <QPointer>
#include <QQuickItem>
#include <QVector>
#include <QQuickWindow>
#include <QString>
#include <QRectF>
#include <QWindow>

#include <algorithm>
#include <cstdlib>
#include <cstring>

static bool isAuxiliaryWindow(const QString &title) {
    return title == QStringLiteral("AMuseic MiniPlayer")
        || title == QStringLiteral("Amuseic MiniPlayer");
}

// Returns the visible main window: the one the QML root names explicitly,
// else the largest non-mini-player window.
static QQuickWindow *mainWindow() {
    QQuickWindow *named = nullptr;
    QQuickWindow *best = nullptr;
    qreal bestArea = -1;
    const QWindowList windows = QGuiApplication::topLevelWindows();
    for (QWindow *window : windows) {
        auto *quick = qobject_cast<QQuickWindow *>(window);
        if (!quick || !quick->isVisible() || isAuxiliaryWindow(quick->title())) {
            continue;
        }
        if (quick->objectName() == QStringLiteral("amuseicMainWindow")) {
            named = quick;
            break;
        }
        const qreal area = qreal(quick->width()) * qreal(quick->height());
        if (area > bestArea) {
            bestArea = area;
            best = quick;
        }
    }
    return named ? named : best;
}

static qreal effectiveOpacity(QQuickItem *item) {
    qreal opacity = 1.0;
    for (QQuickItem *it = item; it; it = it->parentItem()) {
        opacity *= it->opacity();
        if (opacity <= 0) {
            return 0;
        }
    }
    return opacity;
}

struct FindState {
    QQuickItem *exact = nullptr;
    QQuickItem *partial = nullptr;
};

// True when every clipping ancestor still contains the scene-space center.
static bool withinClippingAncestors(QQuickItem *item, const QPointF &sceneCenter) {
    for (QQuickItem *ancestor = item->parentItem(); ancestor; ancestor = ancestor->parentItem()) {
        if (!ancestor->clip()) {
            continue;
        }
        const QPointF local = ancestor->mapFromScene(sceneCenter);
        if (!QRectF(0, 0, ancestor->width(), ancestor->height()).contains(local)) {
            return false;
        }
    }
    return true;
}

static void findWalk(QQuickItem *item, const QString &needle, const QRectF &windowRect, FindState &state) {
    if (!item) {
        return;
    }
    // Children paint on top of the item, so walk them first in reverse order
    // (topmost child first) and test the item itself afterwards.
    const QList<QQuickItem *> children = item->childItems();
    for (qsizetype i = children.size() - 1; i >= 0; --i) {
        findWalk(children[i], needle, windowRect, state);
    }
    if (!item->isVisible() || !item->isEnabled() || effectiveOpacity(item) <= 0) {
        return;
    }
    const QPointF center = item->mapToScene(QPointF(item->width() / 2.0, item->height() / 2.0));
    if (!windowRect.contains(center) || !withinClippingAncestors(item, center)) {
        return;
    }
    const QString text = item->property("text").toString().trimmed();
    const QString objectName = item->objectName().trimmed();
    const bool exact = text.compare(needle, Qt::CaseInsensitive) == 0
        || objectName.compare(needle, Qt::CaseInsensitive) == 0;
    if (exact) {
        if (!state.exact) {
            state.exact = item;
        }
    } else if (!state.partial
        && (text.contains(needle, Qt::CaseInsensitive)
            || objectName.contains(needle, Qt::CaseInsensitive))) {
        state.partial = item;
    }
}

static QString classLabel(const QMetaObject *meta) {
    QString label = QString::fromUtf8(meta ? meta->className() : "");
    if (label.startsWith(QStringLiteral("QQuick"))) {
        label.remove(0, 6);
    }
    return label;
}

static QString describe(QQuickItem *item) {
    return QStringLiteral("%1 \"%2\" (objectName \"%3\")")
        .arg(classLabel(item->metaObject()), item->property("text").toString(), item->objectName());
}

static char *dupUtf8(const QString &text) {
    const QByteArray bytes = text.toUtf8();
    char *buf = static_cast<char *>(std::malloc(static_cast<size_t>(bytes.size()) + 1));
    if (!buf) {
        return nullptr;
    }
    if (!bytes.isEmpty()) {
        std::memcpy(buf, bytes.constData(), static_cast<size_t>(bytes.size()));
    }
    buf[bytes.size()] = '\0';
    return buf;
}

extern "C" int amuseic_debug_grab(const char *path_utf8, int *out_w, int *out_h) {
    if (!path_utf8 || !*path_utf8) {
        return 0;
    }
    QQuickWindow *window = mainWindow();
    if (!window) {
        return 0;
    }
    const QString path = QString::fromUtf8(path_utf8);
    const QFileInfo info(path);
    if (!info.absolutePath().isEmpty()) {
        QDir().mkpath(info.absolutePath());
    }
    const QImage image = window->grabWindow();
    if (image.isNull()) {
        return 0;
    }
    if (!image.save(path, "PNG")) {
        return 0;
    }
    if (out_w) {
        *out_w = image.width();
    }
    if (out_h) {
        *out_h = image.height();
    }
    return 1;
}

extern "C" int amuseic_debug_click(double x, double y) {
    QQuickWindow *window = mainWindow();
    if (!window) {
        return 0;
    }
    const QPointF localPos(x, y);
    if (!QRectF(0, 0, window->width(), window->height()).contains(localPos)) {
        return 0;
    }
    window->requestActivate();
    const QPointF globalPos(window->mapToGlobal(localPos.toPoint()));
    QMouseEvent move(QEvent::MouseMove, localPos, localPos, globalPos,
        Qt::NoButton, Qt::NoButton, Qt::NoModifier);
    QMouseEvent press(QEvent::MouseButtonPress, localPos, localPos, globalPos,
        Qt::LeftButton, Qt::LeftButton, Qt::NoModifier);
    QMouseEvent release(QEvent::MouseButtonRelease, localPos, localPos, globalPos,
        Qt::LeftButton, Qt::NoButton, Qt::NoModifier);
    QCoreApplication::sendEvent(window, &move);
    QCoreApplication::sendEvent(window, &press);
    QCoreApplication::sendEvent(window, &release);
    return 1;
}

extern "C" int amuseic_debug_find(const char *needle_utf8, double *out_x, double *out_y, char **out_desc) {
    if (!needle_utf8 || !out_x || !out_y || !out_desc) {
        return 0;
    }
    *out_desc = nullptr;
    const QString needle = QString::fromUtf8(needle_utf8).trimmed();
    if (needle.isEmpty()) {
        return 0;
    }
    QQuickWindow *window = mainWindow();
    if (!window) {
        return 0;
    }
    const QRectF windowRect(0, 0, window->width(), window->height());
    FindState state;
    findWalk(window->contentItem(), needle, windowRect, state);
    QQuickItem *item = state.exact ? state.exact : state.partial;
    if (!item) {
        return 0;
    }
    const QPointF center = item->mapToScene(QPointF(item->width() / 2.0, item->height() / 2.0));
    *out_x = center.x();
    *out_y = center.y();
    *out_desc = dupUtf8(describe(item));
    if (!*out_desc) {
        return 0;
    }
    return 1;
}

extern "C" int amuseic_debug_type(const char *text_utf8) {
    if (!text_utf8) {
        return 0;
    }
    QQuickWindow *window = mainWindow();
    if (!window) {
        return -1;
    }
    window->requestActivate();
    if (!window->activeFocusItem()) {
        return -1;
    }
    const QString text = QString::fromUtf8(text_utf8);
    for (const QChar ch : text) {
        int key = Qt::Key_unknown;
        if (ch.isLetter() || ch.isDigit()) {
            key = ch.toUpper().unicode();
        }
        const QString chText(ch);
        QKeyEvent press(QEvent::KeyPress, key, Qt::NoModifier, chText);
        QKeyEvent release(QEvent::KeyRelease, key, Qt::NoModifier, chText);
        QCoreApplication::sendEvent(window, &press);
        QCoreApplication::sendEvent(window, &release);
    }
    return 1;
}

extern "C" int amuseic_debug_key(const char *sequence_utf8) {
    if (!sequence_utf8) {
        return 0;
    }
    const QString spec = QString::fromUtf8(sequence_utf8).trimmed();
    if (spec.isEmpty()) {
        return 0;
    }
    const QKeySequence sequence = QKeySequence::fromString(spec, QKeySequence::PortableText);
    if (sequence.isEmpty()) {
        return 0;
    }
    const QKeyCombination combination = sequence[0];
    const int key = combination.key();
    if (key == 0 || key == Qt::Key_unknown) {
        return 0;
    }
    QQuickWindow *window = mainWindow();
    if (!window) {
        return -1;
    }
    window->requestActivate();
    if (!window->activeFocusItem()) {
        return -1;
    }
    const Qt::KeyboardModifiers modifiers = combination.keyboardModifiers();
    QKeyEvent press(QEvent::KeyPress, key, modifiers);
    QKeyEvent release(QEvent::KeyRelease, key, modifiers);
    QCoreApplication::sendEvent(window, &press);
    QCoreApplication::sendEvent(window, &release);
    return 1;
}

// Disables mouse click-and-drag scrolling on all QQuickFlickable / ListView / GridView
// items across the entire UI while preserving wheel, trackpad, and touchscreen scrolling.
class DesktopFlickableFilter final : public QObject {
public:
    explicit DesktopFlickableFilter(QObject *parent = nullptr) : QObject(parent) {}

protected:
    bool eventFilter(QObject *watched, QEvent *event) override {
        switch (event->type()) {
        case QEvent::MouseButtonPress: {
            auto *window = qobject_cast<QQuickWindow *>(watched);
            if (!window) {
                break;
            }
            auto *me = static_cast<QMouseEvent *>(event);
            if (me->source() != Qt::MouseEventNotSynthesized) {
                restoreAll();
                break;
            }
            restoreAll();
            if (QQuickItem *root = window->contentItem()) {
                disableFlickablesAt(root, me->position());
            }
            break;
        }
        case QEvent::MouseButtonRelease:
        case QEvent::Wheel:
        case QEvent::TouchBegin:
        case QEvent::UngrabMouse:
        case QEvent::WindowDeactivate:
            if (!m_disabled.isEmpty()) {
                restoreAll();
            }
            break;
        default:
            break;
        }
        return QObject::eventFilter(watched, event);
    }

private:
    void disableFlickablesAt(QQuickItem *item, const QPointF &scenePos) {
        if (!item || !item->isVisible() || !item->isEnabled()) {
            return;
        }
        const QRectF bounds(0, 0, item->width(), item->height());
        const bool inside = bounds.isEmpty() || item->mapRectToScene(bounds).contains(scenePos);
        if (item->clip() && !inside) {
            return;
        }
        if (inside && item->inherits("QQuickFlickable") && item->property("interactive").toBool()) {
            item->setProperty("interactive", false);
            m_disabled.append(QPointer<QQuickItem>(item));
        }
        const QList<QQuickItem *> children = item->childItems();
        for (QQuickItem *child : children) {
            disableFlickablesAt(child, scenePos);
        }
    }

    void restoreAll() {
        for (const QPointer<QQuickItem> &ptr : std::as_const(m_disabled)) {
            if (!ptr.isNull()) {
                ptr->setProperty("interactive", true);
            }
        }
        m_disabled.clear();
    }

    QVector<QPointer<QQuickItem>> m_disabled;
};

extern "C" void amuseic_install_desktop_flickable_filter() {
    static bool installed = false;
    if (installed || !qApp) {
        return;
    }
    installed = true;
    qApp->installEventFilter(new DesktopFlickableFilter(qApp));
}

static QQuickItem *scrollableAt(QQuickItem *item, const QPointF &scenePos) {
    if (!item->isVisible()) {
        return nullptr;
    }
    QList<QQuickItem *> children = item->childItems();
    std::reverse(children.begin(), children.end());
    std::stable_sort(children.begin(), children.end(),
        [](QQuickItem *a, QQuickItem *b) { return a->z() > b->z(); });
    for (QQuickItem *child : children) {
        if (QQuickItem *hit = scrollableAt(child, scenePos)) {
            return hit;
        }
    }
    const bool scrollable = item->inherits("QQuickFlickable")
        && item->contains(item->mapFromScene(scenePos))
        && item->property("interactive").toBool()
        && item->property("contentHeight").toReal() > item->height();
    return scrollable ? item : nullptr;
}

// Moves the Flickable directly: synthetic wheel events do not reach it in a hidden window.
extern "C" int amuseic_debug_scroll(double dy) {
    QQuickWindow *window = mainWindow();
    if (!window) {
        return 0;
    }
    QQuickItem *view = scrollableAt(window->contentItem(),
        QPointF(window->width() / 2.0, window->height() / 2.0));
    if (!view) {
        return -1;
    }
    const qreal maxY = view->property("contentHeight").toReal() - view->height();
    view->setProperty("contentY", qBound(0.0, view->property("contentY").toReal() + dy, maxY));
    return 1;
}

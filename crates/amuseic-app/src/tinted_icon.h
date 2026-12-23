#pragma once

#include <QColor>
#include <QQuickItem>
#include <QUrl>

// Draws a bundled SVG icon in one colour. A single item whose texture lives in the shared atlas,
// so a screen full of icons batches into few draws.
class TintedIcon : public QQuickItem {
    Q_OBJECT

    Q_PROPERTY(QUrl source READ source WRITE setSource NOTIFY sourceChanged)
    Q_PROPERTY(QColor iconColor READ iconColor WRITE setIconColor NOTIFY iconColorChanged)
    Q_PROPERTY(int iconWidth READ iconWidth WRITE setIconWidth NOTIFY iconSizeChanged)
    Q_PROPERTY(int iconHeight READ iconHeight WRITE setIconHeight NOTIFY iconSizeChanged)

public:
    explicit TintedIcon(QQuickItem *parent = nullptr);

    QUrl source() const { return m_source; }
    void setSource(const QUrl &source);

    QColor iconColor() const { return m_iconColor; }
    void setIconColor(const QColor &color);

    int iconWidth() const { return m_iconSize.width(); }
    void setIconWidth(int width) { setIconSize(QSize(width, m_iconSize.height())); }

    int iconHeight() const { return m_iconSize.height(); }
    void setIconHeight(int height) { setIconSize(QSize(m_iconSize.width(), height)); }

signals:
    void sourceChanged();
    void iconColorChanged();
    void iconSizeChanged();

protected:
    QSGNode *updatePaintNode(QSGNode *oldNode, UpdatePaintNodeData *data) override;
    void geometryChange(const QRectF &newGeometry, const QRectF &oldGeometry) override;

private:
    void setIconSize(const QSize &size);

    QUrl m_source;
    QColor m_iconColor = Qt::white;
    QSize m_iconSize{22, 22};
};

#include "tinted_icon.h"

#include <QHash>
#include <QImage>
#include <QImageReader>
#include <QQuickWindow>
#include <QSGGeometryNode>
#include <QSGMaterial>
#include <QSGTexture>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>

namespace {

struct IconVertex {
    float x, y;
    float u, v;
    uchar r, g, b, a;
};

const QSGGeometry::AttributeSet &iconAttributes() {
    static const QSGGeometry::Attribute attributes[] = {
        QSGGeometry::Attribute::create(0, 2, QSGGeometry::FloatType, true),
        QSGGeometry::Attribute::create(1, 2, QSGGeometry::FloatType),
        QSGGeometry::Attribute::create(2, 4, QSGGeometry::UnsignedByteType),
    };
    static const QSGGeometry::AttributeSet set = {3, sizeof(IconVertex), attributes};
    return set;
}

class TintedIconMaterial : public QSGMaterial {
public:
    TintedIconMaterial() { setFlag(Blending, true); }

    QSGMaterialType *type() const override {
        static QSGMaterialType type;
        return &type;
    }

    QSGMaterialShader *createShader(QSGRendererInterface::RenderMode) const override;

    int compare(const QSGMaterial *other) const override {
        const qint64 a = texture->comparisonKey();
        const qint64 b = static_cast<const TintedIconMaterial *>(other)->texture->comparisonKey();
        return a < b ? -1 : (a > b ? 1 : 0);
    }

    std::shared_ptr<QSGTexture> texture;
};

class TintedIconShader : public QSGMaterialShader {
public:
    TintedIconShader() {
        setShaderFileName(VertexStage, QStringLiteral(":/shaders/tinted_icon.vert.qsb"));
        setShaderFileName(FragmentStage, QStringLiteral(":/shaders/tinted_icon.frag.qsb"));
    }

    bool updateUniformData(RenderState &state, QSGMaterial *, QSGMaterial *) override {
        bool changed = false;
        QByteArray *buffer = state.uniformData();
        if (state.isMatrixDirty()) {
            const QMatrix4x4 matrix = state.combinedMatrix();
            std::memcpy(buffer->data(), matrix.constData(), 64);
            changed = true;
        }
        if (state.isOpacityDirty()) {
            const float opacity = state.opacity();
            std::memcpy(buffer->data() + 64, &opacity, 4);
            changed = true;
        }
        return changed;
    }

    void updateSampledImage(RenderState &state, int binding, QSGTexture **texture,
                            QSGMaterial *newMaterial, QSGMaterial *) override {
        if (binding != 1) return;
        QSGTexture *icon = static_cast<TintedIconMaterial *>(newMaterial)->texture.get();
        icon->setFiltering(QSGTexture::Linear);
        icon->commitTextureOperations(state.rhi(), state.resourceUpdateBatch());
        *texture = icon;
    }
};

QSGMaterialShader *TintedIconMaterial::createShader(QSGRendererInterface::RenderMode) const {
    return new TintedIconShader;
}

struct IconKey {
    QUrl source;
    QSize size;

    bool operator==(const IconKey &o) const { return size == o.size && source == o.source; }
    bool operator!=(const IconKey &o) const { return !(*this == o); }
};

size_t qHash(const IconKey &key, size_t seed = 0) {
    return qHashMulti(seed, key.source, key.size.width(), key.size.height());
}

// Both caches are only touched while the GUI thread is blocked in a scene graph sync.
QImage iconImage(const IconKey &key) {
    static QHash<IconKey, QImage> images;
    const auto cached = images.constFind(key);
    if (cached != images.constEnd()) return *cached;

    QImageReader reader(key.source.scheme() == QLatin1String("qrc")
        ? QLatin1Char(':') + key.source.path()
        : key.source.toLocalFile());
    const QSizeF original = reader.size();
    if (!original.isEmpty()) {
        const qreal scale = std::min(key.size.width() / original.width(), key.size.height() / original.height());
        reader.setScaledSize(QSize(qRound(original.width() * scale), qRound(original.height() * scale)));
    }
    const QImage image = reader.read();
    if (image.isNull()) {
        qWarning("[tinted-icon] cannot load %s: %s", qPrintable(key.source.toString()), qPrintable(reader.errorString()));
    }
    images.insert(key, image);
    return image;
}

std::shared_ptr<QSGTexture> iconTexture(QQuickWindow *window, const IconKey &key) {
    static QHash<std::pair<QQuickWindow *, IconKey>, std::weak_ptr<QSGTexture>> textures;
    std::weak_ptr<QSGTexture> &slot = textures[{window, key}];
    if (auto shared = slot.lock()) return shared;

    const QImage image = iconImage(key);
    if (image.isNull()) return nullptr;
    std::shared_ptr<QSGTexture> texture(window->createTextureFromImage(
        image, QQuickWindow::CreateTextureOptions(QQuickWindow::TextureHasAlphaChannel) | QQuickWindow::TextureCanUseAtlas));
    slot = texture;
    return texture;
}

class TintedIconNode : public QSGGeometryNode {
public:
    TintedIconNode() : m_geometry(iconAttributes(), 4) {
        setGeometry(&m_geometry);
        setMaterial(&material);
    }

    TintedIconMaterial material;
    IconKey key;

private:
    QSGGeometry m_geometry;
};

}

TintedIcon::TintedIcon(QQuickItem *parent) : QQuickItem(parent) {
    setFlag(ItemHasContents, true);
    setImplicitSize(m_iconSize.width(), m_iconSize.height());
}

void TintedIcon::setSource(const QUrl &source) {
    if (m_source == source) return;
    m_source = source;
    emit sourceChanged();
    update();
}

void TintedIcon::setIconColor(const QColor &color) {
    if (m_iconColor == color) return;
    m_iconColor = color;
    emit iconColorChanged();
    update();
}

void TintedIcon::setIconSize(const QSize &size) {
    if (m_iconSize == size) return;
    m_iconSize = size;
    setImplicitSize(size.width(), size.height());
    emit iconSizeChanged();
    update();
}

void TintedIcon::geometryChange(const QRectF &newGeometry, const QRectF &oldGeometry) {
    QQuickItem::geometryChange(newGeometry, oldGeometry);
    if (newGeometry.size() != oldGeometry.size()) update();
}

QSGNode *TintedIcon::updatePaintNode(QSGNode *oldNode, UpdatePaintNodeData *) {
    auto *node = static_cast<TintedIconNode *>(oldNode);
    if (m_source.isEmpty() || m_iconSize.isEmpty()) {
        delete node;
        return nullptr;
    }

    const IconKey key{m_source, m_iconSize * 2};
    if (!node || node->key != key) {
        std::shared_ptr<QSGTexture> texture = iconTexture(window(), key);
        if (!texture) {
            delete node;
            return nullptr;
        }
        if (!node) node = new TintedIconNode;
        node->key = key;
        node->material.texture = std::move(texture);
        node->markDirty(QSGNode::DirtyMaterial);
    }

    const QSizeF drawn = QSizeF(node->material.texture->textureSize()).scaled(m_iconSize, Qt::KeepAspectRatio);
    // Off the device pixel grid the icon would be resampled and look soft.
    const qreal dpr = window()->effectiveDevicePixelRatio();
    const float left = std::round((width() - drawn.width()) / 2 * dpr) / dpr;
    const float top = std::round((height() - drawn.height()) / 2 * dpr) / dpr;
    const float right = left + drawn.width();
    const float bottom = top + drawn.height();
    const QRectF uv = node->material.texture->normalizedTextureSubRect();
    const float u0 = uv.left(), v0 = uv.top(), u1 = uv.right(), v1 = uv.bottom();
    const uchar r = m_iconColor.red(), g = m_iconColor.green(), b = m_iconColor.blue(), a = m_iconColor.alpha();

    auto *vertices = static_cast<IconVertex *>(node->geometry()->vertexData());
    vertices[0] = {left, top, u0, v0, r, g, b, a};
    vertices[1] = {left, bottom, u0, v1, r, g, b, a};
    vertices[2] = {right, top, u1, v0, r, g, b, a};
    vertices[3] = {right, bottom, u1, v1, r, g, b, a};
    node->markDirty(QSGNode::DirtyGeometry);
    return node;
}

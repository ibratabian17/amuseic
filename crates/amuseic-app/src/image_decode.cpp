#include <QColorSpace>
#include <QImage>
#include <QString>
#include <cstddef>
#include <cstdint>
#include <cstring>

extern "C" int amuseic_decode_image_rgba(
    const uint8_t *data,
    size_t len,
    uint32_t target_size,
    uint8_t *out_rgba) {
    if (!data || len == 0 || !out_rgba || target_size == 0 || target_size > 256) {
        return 0;
    }
    QImage img;
    if (!img.loadFromData(data, static_cast<int>(len))) {
        return 0;
    }
    QImage scaled = img.scaled(
        static_cast<int>(target_size),
        static_cast<int>(target_size),
        Qt::IgnoreAspectRatio,
        Qt::SmoothTransformation);
    const QColorSpace cs = scaled.colorSpace();
    if (cs.isValid() && cs != QColorSpace::SRgb) {
#if QT_VERSION >= QT_VERSION_CHECK(6, 8, 0)
        scaled.convertToColorSpace(QColorSpace::SRgb, QImage::Format_RGBA8888);
#else
        scaled = scaled.convertToFormat(QImage::Format_RGBA8888);
        scaled.convertToColorSpace(QColorSpace::SRgb);
#endif
    } else if (scaled.format() != QImage::Format_RGBA8888) {
        scaled = scaled.convertToFormat(QImage::Format_RGBA8888);
    }
    if (scaled.isNull() || scaled.width() != static_cast<int>(target_size)
        || scaled.height() != static_cast<int>(target_size)) {
        return 0;
    }
    const size_t row_bytes = static_cast<size_t>(target_size) * 4;
    for (int y = 0; y < scaled.height(); ++y) {
        std::memcpy(
            out_rgba + static_cast<size_t>(y) * row_bytes,
            scaled.constScanLine(y),
            row_bytes);
    }
    return 1;
}

extern "C" bool amuseic_save_png_thumbnail(const uint8_t *data, size_t len, int max_size, const char *path) {
    QImage img;
    if (!img.loadFromData(data, static_cast<int>(len))) {
        return false;
    }
    return img.scaled(max_size, max_size, Qt::KeepAspectRatio, Qt::SmoothTransformation)
        .save(QString::fromUtf8(path), "PNG");
}

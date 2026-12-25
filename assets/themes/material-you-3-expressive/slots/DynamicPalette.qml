import QtQuick

Item {
    id: slotRoot
    width: 0
    height: 0
    clip: true

    property string artworkUrl: ""
    property string serverBgColor: ""
    property bool isDark: true
    property var themeConfig: ({})
    property int baseThemeRevision: 0

    signal paletteReady(var tokens, var styles)
    signal paletteCleared()

    readonly property bool dynamicEnabled: {
        if (!themeConfig || themeConfig.palette === undefined || themeConfig.palette === null || String(themeConfig.palette).length === 0) {
            return true
        }
        return String(themeConfig.palette).toLowerCase() === "dynamic"
    }

    readonly property string schemeVariant: {
        if (!themeConfig || !themeConfig.dynamic_scheme) return "expressive"
        return String(themeConfig.dynamic_scheme).toLowerCase()
    }

    property string _loadedUrl: ""
    property string _cachedUrl: ""
    property var _cachedSeed: null

    onArtworkUrlChanged: _sync()
    onServerBgColorChanged: _sync()
    onIsDarkChanged: _sync()
    onDynamicEnabledChanged: _sync()
    onSchemeVariantChanged: _sync()
    onBaseThemeRevisionChanged: _sync()
    Component.onCompleted: _sync()

    function _parseHexRgb(hex) {
        const clean = String(hex || "").trim().replace(/^#/, "")
        if (!/^[0-9a-fA-F]{6}$/.test(clean)) return null
        return {
            r: parseInt(clean.slice(0, 2), 16),
            g: parseInt(clean.slice(2, 4), 16),
            b: parseInt(clean.slice(4, 6), 16)
        }
    }

    function _sync() {
        if (!dynamicEnabled) {
            paletteCleared()
            return
        }
        // Utamakan bgColor dari server DAAP/AMP sebelum sampling piksel lokal.
        const srv = _parseHexRgb(serverBgColor)
        if (srv) {
            const hct = _rgbToHct(srv.r, srv.g, srv.b)
            _emitFromHct(hct.h, hct.c, hct.t)
            return
        }
        const url = String(artworkUrl || "").trim()
        if (url.length === 0) {
            paletteCleared()
            return
        }
        if (url === _cachedUrl && _cachedSeed) {
            _emitFromHct(_cachedSeed.h, _cachedSeed.c, _cachedSeed.t)
            return
        }
        if (url === _loadedUrl && samplerCanvas.isImageLoaded(url)) {
            samplerCanvas.requestPaint()
            return
        }
        if (_loadedUrl.length > 0 && _loadedUrl !== url) {
            samplerCanvas.unloadImage(_loadedUrl)
        }
        _loadedUrl = url
        samplerCanvas.loadImage(url)
    }

    function _clamp(v, lo, hi) {
        return Math.max(lo, Math.min(hi, v))
    }

    function _sanitizeDeg(d) {
        let r = d % 360.0
        if (r < 0) r += 360.0
        return r
    }

    function _diffDeg(a, b) {
        return 180.0 - Math.abs(Math.abs(a - b) - 180.0)
    }

    function _toHexByte(n) {
        const h = Math.round(_clamp(n, 0, 255)).toString(16)
        return h.length < 2 ? ("0" + h) : h
    }

    function _blendHex(baseHex, overlayHex, alpha) {
        const b = String(baseHex || "#000000").replace(/^#/, "")
        const o = String(overlayHex || "#ffffff").replace(/^#/, "")
        if (b.length !== 6 || o.length !== 6) return baseHex
        const br = parseInt(b.slice(0, 2), 16)
        const bg = parseInt(b.slice(2, 4), 16)
        const bb = parseInt(b.slice(4, 6), 16)
        const or = parseInt(o.slice(0, 2), 16)
        const og = parseInt(o.slice(2, 4), 16)
        const ob = parseInt(o.slice(4, 6), 16)
        const t = _clamp(alpha, 0.0, 1.0)
        return "#" + _toHexByte(br + (or - br) * t) + _toHexByte(bg + (og - bg) * t) + _toHexByte(bb + (ob - bb) * t)
    }

    function _linearized(c8) {
        const n = c8 / 255.0
        return (n <= 0.040449936 ? (n / 12.92) : Math.pow((n + 0.055) / 1.055, 2.4)) * 100.0
    }

    function _delinearized(lin) {
        const n = _clamp(lin / 100.0, 0.0, 1.0)
        const s = n <= 0.0031308 ? (n * 12.92) : (1.055 * Math.pow(n, 1.0 / 2.4) - 0.055)
        return _clamp(Math.round(s * 255.0), 0, 255)
    }

    function _yFromLstar(lstar) {
        const ft = (lstar + 16.0) / 116.0
        const y = ft > (24.0 / 116.0) ? (ft * ft * ft) : ((116.0 * ft - 16.0) / 903.2962962962963)
        return 100.0 * y
    }

    function _lstarFromY(y) {
        const yn = y / 100.0
        const f = yn > (216.0 / 24389.0) ? Math.cbrt(yn) : ((24389.0 / 27.0) * yn + 16.0) / 116.0
        return 116.0 * f - 16.0
    }

    readonly property var _vc: ({
        n: 0.18418651851244416,
        aw: 29.980997194447333,
        nbb: 1.0169191804458755,
        ncb: 1.0169191804458755,
        c: 0.69,
        nc: 1.0,
        rgbD: [1.02117770275752, 0.9863077294280124, 0.9339605082802299],
        fl: 0.3884814537800353,
        flRoot: 0.7894826179304937,
        z: 1.909169568483652
    })

    function _rgbToHct(r8, g8, b8) {
        const rl = _linearized(r8)
        const gl = _linearized(g8)
        const bl = _linearized(b8)
        const x = 0.41233895 * rl + 0.35762064 * gl + 0.18051042 * bl
        const y = 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
        const z = 0.01932141 * rl + 0.11916382 * gl + 0.95034478 * bl
        const tone = _lstarFromY(y)

        const rT = 0.401288 * x + 0.650173 * y - 0.051461 * z
        const gT = -0.250268 * x + 1.204414 * y + 0.045854 * z
        const bT = -0.002079 * x + 0.048952 * y + 0.953127 * z

        const rD = _vc.rgbD[0] * rT
        const gD = _vc.rgbD[1] * gT
        const bD = _vc.rgbD[2] * bT

        const adapt = function(v) {
            const p = Math.pow((_vc.fl * Math.abs(v)) / 100.0, 0.42)
            return ((v < 0 ? -1.0 : 1.0) * 400.0 * p) / (p + 27.13)
        }
        const rA = adapt(rD)
        const gA = adapt(gD)
        const bA = adapt(bD)

        const a = (11.0 * rA - 12.0 * gA + bA) / 11.0
        const b = (rA + gA - 2.0 * bA) / 9.0
        const u = (20.0 * rA + 20.0 * gA + 21.0 * bA) / 20.0
        const p2 = (40.0 * rA + 20.0 * gA + bA) / 20.0

        const hue = _sanitizeDeg((Math.atan2(b, a) * 180.0) / Math.PI)
        const ac = p2 * _vc.nbb
        const j = 100.0 * Math.pow(Math.max(0.0, ac / _vc.aw), _vc.c * _vc.z)
        const huePrime = hue < 20.14 ? (hue + 360.0) : hue
        const eHue = 0.25 * (Math.cos((huePrime * Math.PI) / 180.0 + 2.0) + 3.8)
        const p1 = (50000.0 / 13.0) * eHue * _vc.nc * _vc.ncb
        const t = (p1 * Math.hypot(a, b)) / (u + 0.305)
        const alpha = Math.pow(t, 0.9) * Math.pow(1.64 - Math.pow(0.29, _vc.n), 0.73)
        const chroma = alpha * Math.sqrt(Math.max(0.0, j / 100.0))
        return { h: hue, c: chroma, t: tone }
    }

    function _cam16JchToLinearRgb(j, c, hDeg) {
        const alpha = (c === 0.0 || j === 0.0) ? 0.0 : (c / Math.sqrt(j / 100.0))
        const t = Math.pow(alpha / Math.pow(1.64 - Math.pow(0.29, _vc.n), 0.73), 1.0 / 0.9)
        const hRad = (hDeg * Math.PI) / 180.0
        const eHue = 0.25 * (Math.cos(hRad + 2.0) + 3.8)
        const ac = _vc.aw * Math.pow(j / 100.0, 1.0 / (_vc.c * _vc.z))
        const p1 = eHue * (50000.0 / 13.0) * _vc.nc * _vc.ncb
        const p2 = ac / _vc.nbb

        const hSin = Math.sin(hRad)
        const hCos = Math.cos(hRad)
        const gamma = (23.0 * (p2 + 0.305) * t) / (23.0 * p1 + 11.0 * t * hCos + 108.0 * t * hSin)
        const a = gamma * hCos
        const b = gamma * hSin
        const rA = (460.0 * p2 + 451.0 * a + 288.0 * b) / 1403.0
        const gA = (460.0 * p2 - 891.0 * a - 261.0 * b) / 1403.0
        const bA = (460.0 * p2 - 220.0 * a - 6300.0 * b) / 1403.0

        const unadapt = function(v) {
            const base = Math.max(0.0, (27.13 * Math.abs(v)) / (400.0 - Math.abs(v)))
            return (v < 0 ? -1.0 : 1.0) * (100.0 / _vc.fl) * Math.pow(base, 1.0 / 0.42)
        }
        const rC = unadapt(rA) / _vc.rgbD[0]
        const gC = unadapt(gA) / _vc.rgbD[1]
        const bC = unadapt(bA) / _vc.rgbD[2]

        const x = 1.8620678550872327 * rC - 1.0112546305316843 * gC + 0.14918677544445175 * bC
        const y = 0.38752654323613715 * rC + 0.6214474419314755 * gC - 0.008973985167612518 * bC
        const z = -0.015841498849333856 * rC - 0.03412293802851557 * gC + 1.0499644368778496 * bC

        const rl = 3.2413774792388685 * x - 1.5376652402851851 * y - 0.49885366846268053 * z
        const gl = -0.9691452513005321 * x + 1.8758853451067872 * y + 0.04156585616912061 * z
        const bl = 0.05562093689691305 * x - 0.20395524564742123 * y + 1.0571799111220335 * z
        return { r: rl, g: gl, b: bl, y: y }
    }

    function _solveChromaAtTone(hDeg, cTarget, tone) {
        const targetY = _yFromLstar(tone)
        let loJ = 0.0
        let hiJ = 100.0
        let best = null
        for (let i = 0; i < 14; i++) {
            const midJ = (loJ + hiJ) * 0.5
            const res = _cam16JchToLinearRgb(midJ, cTarget, hDeg)
            if (Math.abs(res.y - targetY) < 0.01) {
                best = res
                break
            }
            if (res.y < targetY) loJ = midJ
            else hiJ = midJ
            best = res
        }
        return best
    }

    function _inGamut(rgb) {
        return rgb && rgb.r >= -0.05 && rgb.r <= 100.05 && rgb.g >= -0.05 && rgb.g <= 100.05 && rgb.b >= -0.05 && rgb.b <= 100.05
    }

    function _hctToHex(hDeg, cTarget, tone) {
        if (tone <= 0.05) return "#000000"
        if (tone >= 99.95) return "#ffffff"
        const h = _sanitizeDeg(hDeg)
        const c = Math.max(0.0, cTarget)
        const direct = _solveChromaAtTone(h, c, tone)
        if (_inGamut(direct)) {
            return "#" + _toHexByte(_delinearized(direct.r)) + _toHexByte(_delinearized(direct.g)) + _toHexByte(_delinearized(direct.b))
        }
        let lo = 0.0
        let hi = c
        let best = _solveChromaAtTone(h, 0.0, tone)
        for (let i = 0; i < 11; i++) {
            const mid = (lo + hi) * 0.5
            const cand = _solveChromaAtTone(h, mid, tone)
            if (_inGamut(cand)) {
                best = cand
                lo = mid
            } else {
                hi = mid
            }
        }
        return "#" + _toHexByte(_delinearized(best.r)) + _toHexByte(_delinearized(best.g)) + _toHexByte(_delinearized(best.b))
    }

    function _rotatedHue(hDeg, breakpoints, rotations) {
        const h = _sanitizeDeg(hDeg)
        for (let i = 0; i < breakpoints.length - 1; i++) {
            if (h >= breakpoints[i] && h < breakpoints[i + 1]) {
                return _sanitizeDeg(h + rotations[i])
            }
        }
        return h
    }

    function _extractSeedHct(data) {
        const quantMap = {}
        let totalPop = 0
        for (let i = 0; i < data.length; i += 4) {
            if (data[i + 3] < 200) continue
            const qr = (data[i] >> 3) << 3
            const qg = (data[i + 1] >> 3) << 3
            const qb = (data[i + 2] >> 3) << 3
            const key = (qr << 16) | (qg << 8) | qb
            quantMap[key] = (quantMap[key] || 0) + 1
            totalPop += 1
        }
        if (totalPop === 0) {
            return _rgbToHct(0xb7, 0x5f, 0x38)
        }

        const huePop = []
        for (let i = 0; i < 360; i++) huePop.push(0)
        const entries = []
        const keys = Object.keys(quantMap)
        for (let i = 0; i < keys.length; i++) {
            const k = Number(keys[i])
            const pop = quantMap[k]
            const hct = _rgbToHct((k >> 16) & 255, (k >> 8) & 255, k & 255)
            const hBin = Math.floor(hct.h) % 360
            huePop[hBin] += pop
            entries.push({ hct: hct, pop: pop })
        }

        const excited = []
        for (let h = 0; h < 360; h++) {
            let sum = 0
            for (let off = -14; off <= 15; off++) {
                sum += huePop[(h + off + 360) % 360]
            }
            excited.push(sum / totalPop)
        }

        const scored = []
        for (let i = 0; i < entries.length; i++) {
            const hct = entries[i].hct
            const hBin = Math.round(hct.h) % 360
            const prop = excited[hBin]
            if (hct.c < 5.0 || prop <= 0.01) continue
            const propScore = prop * 100.0 * 0.70
            const cWeight = hct.c < 48.0 ? 0.1 : 0.3
            const cScore = (hct.c - 48.0) * cWeight
            scored.push({ hct: hct, score: propScore + cScore })
        }

        if (scored.length === 0) {
            return _rgbToHct(0x42, 0x85, 0xf4)
        }
        scored.sort(function(a, b) { return b.score - a.score })
        return scored[0].hct
    }

    function _buildPalettes(h, c) {
        const v = schemeVariant
        if (v === "tonal_spot") {
            return {
                priH: h, priC: 36.0,
                secH: h, secC: 16.0,
                terH: _sanitizeDeg(h + 60.0), terC: 24.0,
                neuH: h, neuC: 6.0,
                nvH: h, nvC: 8.0
            }
        }
        if (v === "vibrant") {
            return {
                priH: h, priC: 200.0,
                secH: _rotatedHue(h, [0, 41, 61, 101, 131, 181, 251, 301, 360], [18, 15, 10, 12, 15, 18, 15, 12, 18]), secC: 24.0,
                terH: _rotatedHue(h, [0, 41, 61, 101, 131, 181, 251, 301, 360], [35, 30, 20, 25, 30, 35, 30, 25, 35]), terC: 32.0,
                neuH: h, neuC: 10.0,
                nvH: h, nvC: 12.0
            }
        }
        if (v === "fidelity") {
            return {
                priH: h, priC: Math.max(c, 28.0),
                secH: h, secC: Math.max(c - 32.0, c * 0.5),
                terH: _sanitizeDeg(h + 45.0), terC: Math.max(c * 0.85, 24.0),
                neuH: h, neuC: Math.max(2.0, c / 8.0),
                nvH: h, nvC: Math.max(4.0, c / 8.0 + 4.0)
            }
        }
        if (v === "neutral") {
            return {
                priH: h, priC: 12.0,
                secH: h, secC: 8.0,
                terH: h, terC: 16.0,
                neuH: h, neuC: 2.0,
                nvH: h, nvC: 2.0
            }
        }
        if (v === "monochrome") {
            return {
                priH: h, priC: 0.0,
                secH: h, secC: 0.0,
                terH: h, terC: 0.0,
                neuH: h, neuC: 0.0,
                nvH: h, nvC: 0.0
            }
        }
        return {
            priH: _sanitizeDeg(h + 240.0), priC: 40.0,
            secH: _rotatedHue(h, [0, 21, 51, 121, 151, 191, 271, 321, 360], [45, 95, 45, 20, 45, 90, 45, 45, 45]), secC: 24.0,
            terH: _rotatedHue(h, [0, 21, 51, 121, 151, 191, 271, 321, 360], [120, 120, 20, 45, 20, 15, 20, 120, 120]), terC: 32.0,
            neuH: _sanitizeDeg(h + 15.0), neuC: 8.0,
            nvH: _sanitizeDeg(h + 15.0), nvC: 12.0
        }
    }

    function _emitFromHct(h, c, t) {
        const pal = _buildPalettes(h, c)
        const p = isDark ? {
            surface: _hctToHex(pal.neuH, pal.neuC, 6),
            low: _hctToHex(pal.neuH, pal.neuC, 10),
            container: _hctToHex(pal.neuH, pal.neuC, 12),
            high: _hctToHex(pal.neuH, pal.neuC, 17),
            highest: _hctToHex(pal.neuH, pal.neuC, 22),
            primary: _hctToHex(pal.priH, pal.priC, 80),
            onPrimary: _hctToHex(pal.priH, pal.priC, 20),
            primaryContainer: _hctToHex(pal.priH, pal.priC, 30),
            onPrimaryContainer: _hctToHex(pal.priH, pal.priC, 90),
            secondary: _hctToHex(pal.secH, pal.secC, 80),
            onSecondary: _hctToHex(pal.secH, pal.secC, 20),
            secondaryContainer: _hctToHex(pal.secH, pal.secC, 30),
            onSecondaryContainer: _hctToHex(pal.secH, pal.secC, 90),
            tertiary: _hctToHex(pal.terH, pal.terC, 80),
            onSurface: _hctToHex(pal.neuH, pal.neuC, 90),
            onSurfaceVariant: _hctToHex(pal.nvH, pal.nvC, 80),
            outline: _hctToHex(pal.nvH, pal.nvC, 60),
            outlineVariant: _hctToHex(pal.nvH, pal.nvC, 30),
            error: "#ffb4ab",
            errorContainer: "#93000a",
            onErrorContainer: "#ffdad6",
            shadow: "#5c000000",
            scrim: "#52000000"
        } : {
            surface: _hctToHex(pal.neuH, pal.neuC, 98),
            low: _hctToHex(pal.neuH, pal.neuC, 96),
            container: _hctToHex(pal.neuH, pal.neuC, 94),
            high: _hctToHex(pal.neuH, pal.neuC, 92),
            highest: _hctToHex(pal.neuH, pal.neuC, 90),
            primary: _hctToHex(pal.priH, pal.priC, 40),
            onPrimary: "#ffffff",
            primaryContainer: _hctToHex(pal.priH, pal.priC, 90),
            onPrimaryContainer: _hctToHex(pal.priH, pal.priC, 10),
            secondary: _hctToHex(pal.secH, pal.secC, 40),
            onSecondary: "#ffffff",
            secondaryContainer: _hctToHex(pal.secH, pal.secC, 90),
            onSecondaryContainer: _hctToHex(pal.secH, pal.secC, 10),
            tertiary: _hctToHex(pal.terH, pal.terC, 40),
            onSurface: _hctToHex(pal.neuH, pal.neuC, 10),
            onSurfaceVariant: _hctToHex(pal.nvH, pal.nvC, 30),
            outline: _hctToHex(pal.nvH, pal.nvC, 50),
            outlineVariant: _hctToHex(pal.nvH, pal.nvC, 80),
            error: "#ba1a1a",
            errorContainer: "#ffdad6",
            onErrorContainer: "#410002",
            shadow: "#241d1b20",
            scrim: "#521d1b20"
        }

        const fs = {
            surface: _hctToHex(pal.neuH, pal.neuC, 6),
            high: _hctToHex(pal.neuH, pal.neuC, 17),
            highest: _hctToHex(pal.neuH, pal.neuC, 22),
            primary: _hctToHex(pal.priH, pal.priC, 80),
            onPrimary: _hctToHex(pal.priH, pal.priC, 20),
            secondaryContainer: _hctToHex(pal.secH, pal.secC, 30),
            onSecondaryContainer: _hctToHex(pal.secH, pal.secC, 90),
            onSurface: _hctToHex(pal.neuH, pal.neuC, 90)
        }

        const tokens = {
            pageBg: p.surface,
            shelfBg: p.low,
            sidebarSurface: p.low,
            navSidebarSelectedState: p.secondaryContainer,
            navigationBorderColor: p.outlineVariant,
            playerBackground: p.high,
            glassMaterialBackground: p.high,
            glassMaterialShadowColor: p.shadow,
            systemPrimary: p.onSurface,
            systemSecondary: p.onSurfaceVariant,
            systemTertiary: p.outline,
            systemQuaternary: p.highest,
            systemQuinary: p.high,
            accentColor: p.primary,
            favoriteColor: p.tertiary,
            destructiveColor: p.error,
            tracklistHoverColor: p.container,
            playerMissingArtworkBg: p.highest,
            playerMissingArtworkIcon: p.onSurfaceVariant,
            modalScrimColor: p.scrim
        }

        const styles = {
            PlayerBar: {
                background: p.high,
                color: p.onSurface,
                shadowColor: p.shadow
            },
            "PlayerBar > .subtitle": {
                color: p.onSurfaceVariant
            },
            "PlayerBar:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "PlayerBar > .controls": {
                background: p.highest,
                color: p.onSurfaceVariant
            },
            "PlayerBar > .controls:hover": {
                background: _blendHex(p.highest, p.onSurface, 0.10),
                color: p.onSurface
            },
            "PlayerBar > .controls:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "PlayerBar > .controls > .hero": {
                background: p.primary,
                color: p.onPrimary
            },
            "PlayerBar > .controls > .hero:hover": {
                background: _blendHex(p.primary, p.onPrimary, 0.08),
                color: p.onPrimary
            },
            NavigationSidebar: {
                background: p.low,
                color: p.onSurface,
                borderColor: p.outlineVariant
            },
            "NavigationSidebar > .section-title": {
                color: p.onSurfaceVariant
            },
            "NavigationSidebar > .item": {
                color: p.onSurfaceVariant
            },
            "NavigationSidebar > .item > .icon": {
                color: p.onSurfaceVariant
            },
            "NavigationSidebar > .item:hover": {
                background: p.high,
                color: p.onSurface
            },
            "NavigationSidebar > .item:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "NavigationSidebar > .item:selected > .icon": {
                color: p.onSecondaryContainer
            },
            SidePanel: {
                background: p.low
            },
            "TrackRow:hover": {
                background: p.container
            },
            "TrackRow:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "TrackRow > .divider": {
                background: "transparent"
            },
            SettingsModal: {
                background: p.high
            },
            "SettingsModal::backdrop": {
                background: p.scrim
            },
            "SettingsModal > .sidebar": {
                background: p.low
            },
            "SettingsModal > .sidebar > .item:hover": {
                background: p.high
            },
            "SettingsModal > .sidebar > .item:selected": {
                background: p.secondaryContainer
            },
            "SettingsModal > .group": {
                background: p.container
            },
            "SettingsModal > .divider": {
                background: p.high
            },
            "SettingsModal > .section-title": {
                color: p.primary
            },
            ContextMenu: {
                background: p.high,
                color: p.onSurface,
                shadowColor: p.shadow
            },
            "ContextMenu > .item:hover": {
                background: p.secondaryContainer
            },
            Button: {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "Button:hover": {
                background: p.primaryContainer,
                color: p.onPrimaryContainer
            },
            "Button.primary": {
                background: p.primary,
                color: p.onPrimary
            },
            "Button.primary:hover": {
                background: _blendHex(p.primary, p.onPrimary, 0.08),
                color: p.onPrimary
            },
            "Button.icon": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "Button.icon:hover": {
                background: p.highest,
                color: p.onSurface
            },
            "Button.icon:selected": {
                background: p.primaryContainer,
                color: p.onPrimaryContainer
            },
            "Button:destructive": {
                background: p.errorContainer,
                color: p.onErrorContainer
            },
            Switch: {
                background: p.highest,
                borderColor: p.outline
            },
            "Switch::thumb": {
                background: p.outline
            },
            "Switch:hover::thumb": {
                background: p.onSurfaceVariant
            },
            "Switch:selected": {
                background: p.primary
            },
            "Switch:selected::thumb": {
                background: p.onPrimary
            },
            "Switch:selected:hover::thumb": {
                background: p.primaryContainer
            },
            "Switch:selected::icon": {
                color: p.primary
            },
            Input: {
                background: p.highest,
                color: p.onSurface,
                borderColor: p.outline
            },
            "Input:focus": {
                borderColor: p.primary
            },
            "Slider::track": {
                background: p.secondaryContainer
            },
            "Slider::track:active": {
                background: p.primary
            },
            "Slider::thumb": {
                background: p.primary
            },
            ScrollBar: {
                background: p.outline
            },
            "ScrollBar:hover": {
                background: p.primary
            },
            FullscreenPlayer: {
                background: fs.surface
            },
            "FullscreenPlayer > .controls": {
                background: fs.secondaryContainer,
                color: fs.onSecondaryContainer
            },
            "FullscreenPlayer > .controls:hover": {
                background: fs.highest,
                color: fs.onSurface
            },
            "FullscreenPlayer > .controls:selected": {
                background: fs.secondaryContainer,
                color: fs.onSecondaryContainer
            },
            "FullscreenPlayer > .controls > .hero": {
                background: fs.primary,
                color: fs.onPrimary
            },
            "FullscreenPlayer > .controls > .hero:hover": {
                background: _blendHex(fs.primary, fs.onPrimary, 0.08),
                color: fs.onPrimary
            },
            "FullscreenPlayer ContextMenu": {
                background: fs.high,
                color: fs.onSurface,
                shadowColor: "#70000000"
            },
            "FullscreenPlayer Slider::track": {
                background: fs.secondaryContainer
            },
            "FullscreenPlayer Slider::track:active": {
                background: fs.primary
            },
            "FullscreenPlayer Slider::thumb": {
                background: fs.primary
            },
            MobileMiniPlayer: {
                background: p.high,
                color: p.onSurface,
                shadowColor: p.shadow
            },
            "MobileMiniPlayer > .subtitle": {
                color: p.onSurfaceVariant
            },
            "MobileMiniPlayer > .controls": {
                background: p.highest,
                color: p.onSurfaceVariant
            },
            "MobileMiniPlayer > .controls:hover": {
                background: _blendHex(p.highest, p.onSurface, 0.10),
                color: p.onSurface
            },
            MobileTabBar: {
                background: p.low,
                color: p.onSurface,
                shadowColor: p.shadow
            },
            "MobileTabBar > .item": {
                color: p.onSurfaceVariant
            },
            "MobileTabBar > .item > .icon": {
                color: p.onSurfaceVariant
            },
            "MobileTabBar > .item:hover": {
                background: p.high,
                color: p.onSurface
            },
            "MobileTabBar > .item:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "MobileTabBar > .item:selected > .icon": {
                color: p.onSecondaryContainer
            },
            "TopMobileHeader Button.icon": {
                background: p.high,
                color: p.onSurface,
                shadowColor: p.shadow
            },
            "TopMobileHeader Button.icon:hover": {
                background: p.highest,
                color: p.onSurface
            },
            "VideoPlayer > .controls": {
                background: fs.secondaryContainer,
                color: fs.onSecondaryContainer
            },
            "VideoPlayer > .controls:hover": {
                background: fs.highest,
                color: fs.onSurface
            },
            "VideoPlayer > .controls:selected": {
                background: fs.primary,
                color: fs.onPrimary
            },
            "CatalogPage > .pill": {
                background: p.high,
                color: p.onSurfaceVariant
            },
            "CatalogPage > .pill:hover": {
                background: p.highest,
                color: p.onSurface
            },
            "CatalogPage > .pill:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "CatalogPage > .item:hover": {
                background: p.container
            },
            "SearchPage > .pill": {
                background: p.high,
                color: p.onSurfaceVariant
            },
            "SearchPage > .pill:selected": {
                background: p.secondaryContainer,
                color: p.onSecondaryContainer
            },
            "LibraryPage > .item:hover": {
                background: p.container
            }
        }

        paletteReady(tokens, styles)
    }

    Canvas {
        id: samplerCanvas
        width: 48
        height: 48
        opacity: 0
        renderTarget: Canvas.Image

        onImageLoaded: {
            if (slotRoot.dynamicEnabled && slotRoot._loadedUrl.length > 0 && isImageLoaded(slotRoot._loadedUrl)) {
                requestPaint()
            }
        }

        onPaint: {
            const url = slotRoot._loadedUrl
            if (!slotRoot.dynamicEnabled || url.length === 0 || !isImageLoaded(url)) return
            const ctx = getContext("2d")
            ctx.clearRect(0, 0, width, height)
            ctx.drawImage(url, 0, 0, width, height)
            const imgData = ctx.getImageData(0, 0, width, height)
            if (!imgData || !imgData.data || imgData.data.length === 0) return
            const seed = slotRoot._extractSeedHct(imgData.data)
            slotRoot._cachedUrl = url
            slotRoot._cachedSeed = seed
            slotRoot._emitFromHct(seed.h, seed.c, seed.t)
        }
    }
}

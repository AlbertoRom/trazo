package com.trazo.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Xml
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity(), LocationListener {

    companion object {
        private const val REQ_GPX = 10
        private const val REQ_LOC = 11
        private const val OFF_ROUTE_M = 60.0
        private val PISTA = Color.parseColor("#93C572")
        private val PISTA_DARK = Color.parseColor("#4F7A2A")
        private val CASING = Color.parseColor("#2F4A1A")
        private val INK = Color.parseColor("#1E2A16")
        private val MUTED = Color.parseColor("#6B7563")
        private val WARN = Color.parseColor("#D9672B")
    }

    private class Gpx(val name: String?, val pts: List<GeoPoint>, val ele: DoubleArray)

    private lateinit var map: MapView
    private lateinit var elev: ElevationView
    private lateinit var tvTitle: TextView
    private lateinit var tvDist: TextView
    private lateinit var tvGain: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvStatus: TextView
    private lateinit var stats: LinearLayout
    private lateinit var segs: List<TextView>
    private lateinit var btnFollow: TextView

    private val prefs by lazy { getSharedPreferences("trazo", MODE_PRIVATE) }
    private val d by lazy { resources.displayMetrics.density }
    private val es = Locale("es", "ES")

    private var lm: LocationManager? = null
    private var askedPermission = false
    private var lastGpsAt = 0L
    private var lastLoc: GeoPoint? = null
    private var firstFix = true

    private var pts: List<GeoPoint> = emptyList()
    private var cum = DoubleArray(0)
    private var lastIdx = 0
    private val routeOverlays = mutableListOf<Overlay>()
    private var doneLine: Polyline? = null
    private var me: Marker? = null
    private var follow = false
    private var styleIdx = 0

    // Estilos de mapa (todos sin API key)
    private val styles: List<Pair<String, ITileSource>> by lazy {
        listOf(
            "Claro" to object : OnlineTileSourceBase(
                "EsriTopo", 0, 19, 256, ".jpg",
                arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/"),
                "© Esri, OpenStreetMap"
            ) {
                override fun getTileURLString(pMapTileIndex: Long): String =
                    baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                        MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
            },
            "Relieve" to XYTileSource(
                "OpenTopoMap", 0, 17, 256, ".png",
                arrayOf(
                    "https://a.tile.opentopomap.org/",
                    "https://b.tile.opentopomap.org/",
                    "https://c.tile.opentopomap.org/"
                ),
                "© OpenStreetMap © OpenTopoMap"
            ),
            "Satélite" to object : OnlineTileSourceBase(
                "EsriSat", 0, 19, 256, ".jpg",
                arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
                "© Esri"
            ) {
                override fun getTileURLString(pMapTileIndex: Long): String =
                    baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                        MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
            }
        )
    }

    // ---------- Ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val conf = Configuration.getInstance()
        conf.load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        conf.userAgentValue = packageName
        conf.osmdroidBasePath = File(cacheDir, "osmdroid")
        conf.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")

        setContentView(R.layout.activity_main)
        map = findViewById(R.id.map)
        elev = findViewById(R.id.elev)
        tvTitle = findViewById(R.id.title)
        tvDist = findViewById(R.id.dist)
        tvGain = findViewById(R.id.gain)
        tvLeft = findViewById(R.id.left)
        tvStatus = findViewById(R.id.status)
        stats = findViewById(R.id.stats)
        segs = listOf(findViewById(R.id.segClaro), findViewById(R.id.segRelieve), findViewById(R.id.segSat))
        btnFollow = findViewById(R.id.btnFollow)

        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.isTilesScaledToDpi = true
        map.minZoomLevel = 3.0
        map.controller.setZoom(13.0)
        map.controller.setCenter(GeoPoint(41.3874, 2.1686))
        map.overlays.add(CopyrightOverlay(this))

        styleIdx = prefs.getInt("style", 0).coerceIn(0, styles.size - 1)
        applyStyle()

        findViewById<View>(R.id.btnOpen).setOnClickListener { pickGpx() }
        segs.forEachIndexed { i, seg ->
            seg.setOnClickListener {
                if (i != styleIdx) {
                    styleIdx = i
                    prefs.edit().putInt("style", styleIdx).apply()
                    applyStyle()
                }
            }
        }
        findViewById<View>(R.id.btnFit).setOnClickListener { setFollow(false); fitRoute() }
        btnFollow.setOnClickListener { setFollow(!follow) }

        // Si el usuario arrastra el mapa, dejamos de seguirle
        map.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_MOVE && follow && e.pointerCount >= 1) {
                if (e.historySize > 0) setFollow(false)
            }
            false
        }

        if (!handleIntent(intent)) restoreLast()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        startLocation()
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
        try { lm?.removeUpdates(this) } catch (_: Exception) {}
    }

    // ---------- Abrir GPX ----------

    private fun pickGpx() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try { startActivityForResult(i, REQ_GPX) } catch (e: Exception) { toast("No se puede abrir el selector de archivos") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == REQ_GPX && resultCode == RESULT_OK && uri != null) openUri(uri)
    }

    private fun handleIntent(i: Intent): Boolean {
        val uri = i.data ?: return false
        if (i.action != Intent.ACTION_VIEW) return false
        openUri(uri)
        return true
    }

    private fun openUri(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            loadGpx(bytes, displayName(uri), save = true)
        } catch (e: Exception) {
            toast("No he podido leer el archivo")
        }
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null }

    private fun restoreLast() {
        val f = File(filesDir, "last.gpx")
        if (f.exists()) loadGpx(f.readBytes(), prefs.getString("name", null), save = false)
    }

    private fun parseGpx(bytes: ByteArray): Gpx {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(ByteArrayInputStream(bytes), null)
        val trk = ArrayList<GeoPoint>(); val trkE = ArrayList<Double>()
        val rte = ArrayList<GeoPoint>(); val rteE = ArrayList<Double>()
        var name: String? = null
        var inPt = false; var isRte = false
        var lat = 0.0; var lon = 0.0; var ele = Double.NaN
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name.substringAfter(':')) {
                    "trkpt", "rtept" -> {
                        lat = p.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: Double.NaN
                        lon = p.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: Double.NaN
                        ele = Double.NaN; inPt = true
                        isRte = p.name.endsWith("rtept")
                    }
                    "ele" -> if (inPt) ele = p.nextText().trim().toDoubleOrNull() ?: Double.NaN
                    "name" -> if (!inPt && name == null) name = p.nextText().trim().ifEmpty { null }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                val n = p.name.substringAfter(':')
                if ((n == "trkpt" || n == "rtept") && inPt) {
                    inPt = false
                    if (!lat.isNaN() && !lon.isNaN()) {
                        if (isRte) { rte.add(GeoPoint(lat, lon)); rteE.add(ele) }
                        else { trk.add(GeoPoint(lat, lon)); trkE.add(ele) }
                    }
                }
            }
            ev = p.next()
        }
        return if (trk.size >= 2) Gpx(name, trk, trkE.toDoubleArray())
        else Gpx(name, rte, rteE.toDoubleArray())
    }

    private fun loadGpx(bytes: ByteArray, fileName: String?, save: Boolean) {
        val g = try { parseGpx(bytes) } catch (e: Exception) { null }
        if (g == null || g.pts.size < 2) { toast("No he encontrado ninguna ruta en ese GPX"); return }
        val title = g.name ?: fileName?.removeSuffix(".gpx")?.removeSuffix(".GPX") ?: "Ruta"
        if (save) {
            try {
                File(filesDir, "last.gpx").writeBytes(bytes)
                prefs.edit().putString("name", title).apply()
            } catch (_: Exception) {}
        }

        pts = g.pts
        cum = DoubleArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + pts[i - 1].distanceToAsDouble(pts[i])
        lastIdx = 0

        // Desnivel positivo con un umbral de 3 m para filtrar ruido
        var gain = 0.0; var ref = Double.NaN
        for (e in g.ele) {
            if (e.isNaN()) continue
            if (ref.isNaN()) { ref = e; continue }
            if (e - ref > 3) { gain += e - ref; ref = e } else if (ref - e > 3) ref = e
        }
        val hasEle = g.ele.any { !it.isNaN() }

        tvTitle.text = title
        stats.visibility = View.VISIBLE
        tvDist.text = fmtDist(cum.last())
        tvGain.text = if (hasEle) "${gain.toInt()} m" else "–"
        tvLeft.text = "–"
        setStatus("Ruta cargada. Pulsa Seguirme cuando salgas.", MUTED)

        if (hasEle) { elev.setData(cum, g.ele); elev.visibility = View.VISIBLE }
        else elev.visibility = View.GONE

        drawRoute()
        map.post { fitRoute() }
        lastLoc?.let { updateProgress(it) }
    }

    // ---------- Dibujo ----------

    private fun line(color: Int, widthDp: Float, points: List<GeoPoint>) = Polyline().apply {
        setPoints(points)
        outlinePaint.color = color
        outlinePaint.strokeWidth = widthDp * d
        outlinePaint.strokeCap = Paint.Cap.ROUND
        outlinePaint.strokeJoin = Paint.Join.ROUND
        outlinePaint.isAntiAlias = true
    }

    private fun drawRoute() {
        routeOverlays.forEach { map.overlays.remove(it) }
        routeOverlays.clear()

        val casing = line(CASING, 11f, pts)
        val main = line(PISTA, 6.5f, pts)
        val done = line(PISTA_DARK, 6.5f, listOf(pts[0], pts[0]))
        doneLine = done
        val start = dotMarker(pts.first(), PISTA, Color.WHITE)
        val end = dotMarker(pts.last(), INK, Color.WHITE)
        routeOverlays.addAll(listOf(casing, main, done, start, end))

        // Ruta por debajo del marcador de posición
        var at = 1
        for (o in routeOverlays) { map.overlays.add(min(at, map.overlays.size), o); at++ }
        map.invalidate()
    }

    private fun dotMarker(p: GeoPoint, fill: Int, ring: Int) = Marker(map).apply {
        position = p
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        icon = BitmapDrawable(resources, dotBitmap(fill, ring))
        setOnMarkerClickListener { _, _ -> true }
    }

    private fun dotBitmap(fill: Int, ring: Int): Bitmap {
        val s = (22 * d).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val r = s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ring; c.drawCircle(r, r, r, p)
        p.color = fill; c.drawCircle(r, r, r - 4 * d, p)
        return b
    }

    /** Puntero de posición: círculo pistacho con flecha de dirección cuando te mueves. */
    private fun meBitmap(bearing: Float?): Bitmap {
        val s = (48 * d).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val cx = s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#4093C572"); c.drawCircle(cx, cx, cx, p)
        if (bearing != null) {
            c.save(); c.rotate(bearing, cx, cx)
            val path = Path().apply {
                moveTo(cx, 1.5f * d)
                lineTo(cx + 9 * d, cx - 3 * d)
                lineTo(cx - 9 * d, cx - 3 * d)
                close()
            }
            p.color = PISTA_DARK; c.drawPath(path, p)
            c.restore()
        }
        p.color = Color.WHITE; c.drawCircle(cx, cx, 11.5f * d, p)
        p.color = PISTA_DARK; c.drawCircle(cx, cx, 8.5f * d, p)
        p.color = PISTA; c.drawCircle(cx, cx, 6.5f * d, p)
        return b
    }

    private fun applyStyle() {
        map.setTileSource(styles[styleIdx].second)
        segs.forEachIndexed { i, seg ->
            val on = i == styleIdx
            if (on) seg.setBackgroundResource(R.drawable.seg_on) else seg.background = null
            seg.setTextColor(if (on) INK else MUTED)
        }
    }

    private fun fitRoute() {
        if (pts.size < 2) { lastLoc?.let { map.controller.animateTo(it) }; return }
        try {
            map.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts), true, (56 * d).toInt())
        } catch (_: Exception) {}
    }

    private fun setFollow(on: Boolean) {
        follow = on
        btnFollow.setBackgroundResource(if (on) R.drawable.btn_active else R.drawable.btn_secondary)
        btnFollow.setTextColor(if (on) Color.WHITE else INK)
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val here = lastLoc
            if (here == null) setStatus("Buscando señal GPS…", MUTED)
            else {
                if (map.zoomLevelDouble < 16) map.controller.setZoom(17.0)
                map.controller.animateTo(here)
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // ---------- Ubicación ----------

    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            if (!askedPermission) {
                askedPermission = true
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    REQ_LOC
                )
            } else setStatus("Sin permiso de ubicación: no puedo mostrar dónde estás", WARN)
            return
        }
        val m = getSystemService(LOCATION_SERVICE) as LocationManager
        lm = m
        try {
            var gps = false
            if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this); gps = true
            }
            if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 0f, this)
            }
            val last = (if (gps) m.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null)
                ?: m.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            last?.let { onLocationChanged(it) }
            if (!gps) setStatus("Activa la ubicación (GPS) del móvil", WARN)
        } catch (_: SecurityException) {
        } catch (_: Exception) {}
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOC) startLocation()
    }

    override fun onLocationChanged(location: Location) {
        val now = SystemClock.elapsedRealtime()
        if (location.provider == LocationManager.GPS_PROVIDER) lastGpsAt = now
        else if (now - lastGpsAt < 10_000) return  // con GPS reciente ignoramos la red

        val gp = GeoPoint(location.latitude, location.longitude)
        lastLoc = gp
        val bearing = if (location.hasBearing() && location.hasSpeed() && location.speed > 0.7f) location.bearing else null

        val marker = me ?: Marker(map).also {
            it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            it.setOnMarkerClickListener { _, _ -> true }
            map.overlays.add(it)
            me = it
        }
        marker.position = gp
        marker.icon = BitmapDrawable(resources, meBitmap(bearing))

        if (firstFix) {
            firstFix = false
            if (pts.isEmpty()) { map.controller.setZoom(15.0); map.controller.setCenter(gp) }
        }
        if (follow) map.controller.animateTo(gp)
        updateProgress(gp)
        map.invalidate()
    }

    private fun nearest(gp: GeoPoint): Pair<Int, Double> {
        fun scan(from: Int, to: Int): Pair<Int, Double> {
            var bi = from; var bd = Double.MAX_VALUE
            for (i in from..to) {
                val dd = gp.distanceToAsDouble(pts[i])
                if (dd < bd) { bd = dd; bi = i }
            }
            return bi to bd
        }
        // Primero buscamos cerca del último punto (evita saltos en rutas que se cruzan)
        val local = scan(max(0, lastIdx - 30), min(pts.size - 1, lastIdx + 400))
        return if (local.second <= 80) local else scan(0, pts.size - 1)
    }

    private fun updateProgress(gp: GeoPoint) {
        if (pts.size < 2) return
        val (idx, dist) = nearest(gp)
        lastIdx = idx
        val left = cum.last() - cum[idx]
        tvLeft.text = fmtDist(left)
        if (dist > OFF_ROUTE_M) {
            setStatus("Fuera de ruta · a ${fmtDist(dist)} del trazado", WARN)
        } else {
            val pct = (cum[idx] / max(cum.last(), 1.0) * 100).toInt()
            setStatus("En ruta · $pct % completado", PISTA_DARK)
        }
        doneLine?.setPoints(pts.subList(0, idx + 1) + gp)
        elev.setPos(cum[idx])
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) { startLocation() }
    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) setStatus("Activa la ubicación (GPS) del móvil", WARN)
    }

    // ---------- Utilidades ----------

    private fun fmtDist(m: Double): String =
        if (m < 1000) "${m.toInt()} m" else String.format(es, "%.1f km", m / 1000)

    private fun setStatus(text: String, color: Int) {
        tvStatus.text = text
        tvStatus.setTextColor(color)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}

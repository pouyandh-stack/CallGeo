package com.example.web

import android.util.Log
import com.example.data.export.ExcelExporter
import com.example.data.model.CallRecord
import com.example.data.model.PeerBeacon
import com.example.data.model.SosAlert
import com.example.data.model.UserRole
import com.example.data.model.WebAdminUser
import com.example.security.SecurityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID

class LocalWebServer(
    private val getCalls: () -> List<CallRecord>,
    private val getUsers: () -> List<WebAdminUser>,
    private val getLivePeers: () -> List<PeerBeacon> = { emptyList() },
    private val getSosAlerts: () -> List<SosAlert> = { emptyList() },
    private val onToggleUser: (String) -> Unit,
    private val onCreateUser: (fullName: String, username: String, email: String, phone: String, role: UserRole) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val activeTokens = HashSet<String>()

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var listeningPort: Int = 8888
        private set

    fun start(preferredPort: Int = 8888): Boolean {
        if (isRunning) return true
        return try {
            val socket = try {
                ServerSocket(preferredPort)
            } catch (_: Exception) {
                ServerSocket(0)
            }
            serverSocket = socket
            listeningPort = socket.localPort
            isRunning = true

            serverJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch { handleClient(client) }
                    } catch (e: Exception) {
                        if (!socket.isClosed) {
                            Log.w("LocalWebServer", "Accept error: ${e.message}")
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e("LocalWebServer", "Failed to start web server: ${e.message}")
            isRunning = false
            false
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
    }

    fun getLocalIpAddress(): String {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullPath = parts[1]
                val path = fullPath.substringBefore("?")

                val headers = HashMap<String, String>()
                var contentLength = 0
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim().lowercase()
                        val v = line.substring(idx + 1).trim()
                        headers[k] = v
                        if (k == "content-length") {
                            contentLength = v.toIntOrNull() ?: 0
                        }
                    }
                }

                val body = if (contentLength > 0 && contentLength < 65536) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val r = reader.read(buf, read, contentLength - read)
                        if (r == -1) break
                        read += r
                    }
                    String(buf, 0, read)
                } else {
                    ""
                }

                val out = client.getOutputStream()
                val token = headers["x-auth-token"] ?: extractQueryParam(fullPath, "token")

                when {
                    method == "GET" && path == "/" -> {
                        writeResponse(out, 200, "text/html; charset=utf-8", buildDashboardHtml().toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "POST" && path == "/api/auth" -> {
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        val code = json?.optString("code", "") ?: ""
                        if (SecurityManager.verifyTwoFactorCode(code) || SecurityManager.verifyPin(code)) {
                            val newToken = UUID.randomUUID().toString()
                            synchronized(activeTokens) { activeTokens.add(newToken) }
                            val resp = JSONObject().put("ok", true).put("token", newToken).toString()
                            writeResponse(out, 200, "application/json; charset=utf-8", resp.toByteArray(StandardCharsets.UTF_8))
                        } else {
                            val resp = JSONObject().put("ok", false).put("error", "کد احراز هویت یا پین نادرست است").toString()
                            writeResponse(out, 401, "application/json; charset=utf-8", resp.toByteArray(StandardCharsets.UTF_8))
                        }
                    }
                    !isAuthorized(token) -> {
                        val resp = JSONObject().put("error", "Unauthorized: 2FA required").toString()
                        writeResponse(out, 401, "application/json; charset=utf-8", resp.toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "GET" && path == "/api/calls" -> {
                        val calls = getCalls()
                        val arr = JSONArray()
                        calls.forEach { c ->
                            arr.put(
                                JSONObject()
                                    .put("id", c.id)
                                    .put("callerName", c.callerName)
                                    .put("phoneNumber", c.phoneNumber)
                                    .put("callType", c.callType.name)
                                    .put("callTypeFa", c.callType.titleFa)
                                    .put("timestamp", c.timestamp)
                                    .put("durationSeconds", c.durationSeconds)
                                    .put("durationFormatted", c.formatDuration())
                                    .put("latitude", c.latitude)
                                    .put("longitude", c.longitude)
                                    .put("locationName", c.locationName)
                                    .put("province", c.province)
                                    .put("operatorName", c.operatorName)
                                    .put("notes", c.notes)
                                    .put("securityHash", c.securityHash)
                            )
                        }
                        writeResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "GET" && path == "/api/peers" -> {
                        val peers = getLivePeers()
                        val arr = JSONArray()
                        peers.forEach { p ->
                            arr.put(
                                JSONObject()
                                    .put("phoneNumber", p.phoneNumber)
                                    .put("displayName", p.displayName)
                                    .put("latitude", p.latitude)
                                    .put("longitude", p.longitude)
                                    .put("address", p.address)
                            )
                        }
                        writeResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "GET" && path == "/api/sos" -> {
                        val alerts = getSosAlerts()
                        val arr = JSONArray()
                        alerts.forEach { a ->
                            val photosArr = JSONArray()
                            a.photoBase64List().forEach { photosArr.put(it) }
                            arr.put(
                                JSONObject()
                                    .put("id", a.id)
                                    .put("senderName", a.senderName)
                                    .put("senderPhone", a.senderPhone)
                                    .put("guardianPhone", a.guardianPhone)
                                    .put("latitude", a.latitude)
                                    .put("longitude", a.longitude)
                                    .put("address", a.address)
                                    .put("speedKmh", a.speedKmh)
                                    .put("note", a.note)
                                    .put("timestampMs", a.timestampMs)
                                    .put("photos", photosArr)
                            )
                        }
                        writeResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "GET" && path == "/api/users" -> {
                        val users = getUsers()
                        val arr = JSONArray()
                        users.forEach { u ->
                            arr.put(
                                JSONObject()
                                    .put("id", u.id)
                                    .put("fullName", u.fullName)
                                    .put("username", u.username)
                                    .put("email", u.email)
                                    .put("phoneNumber", u.phoneNumber)
                                    .put("role", u.role)
                                    .put("roleFa", u.userRole.titleFa)
                                    .put("active", u.active)
                                    .put("canExportExcel", u.canExportExcel)
                                    .put("canViewLiveMap", u.canViewLiveMap)
                                    .put("lastLat", u.lastLat)
                                    .put("lastLng", u.lastLng)
                            )
                        }
                        writeResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "POST" && path == "/api/users" -> {
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        if (json != null) {
                            val name = json.optString("fullName", "")
                            val username = json.optString("username", "")
                            val email = json.optString("email", "")
                            val phone = json.optString("phoneNumber", "")
                            val role = UserRole.fromName(json.optString("role", "VIEWER"))
                            if (name.isNotBlank() && username.isNotBlank()) {
                                onCreateUser(name, username, email, phone, role)
                            }
                        }
                        writeResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "POST" && path == "/api/users/toggle" -> {
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        val id = json?.optString("id", "") ?: ""
                        if (id.isNotBlank()) onToggleUser(id)
                        writeResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(StandardCharsets.UTF_8))
                    }
                    method == "GET" && path == "/api/export.xlsx" -> {
                        val bytes = ExcelExporter.generateExcelXlsxBytes(getCalls())
                        writeResponse(
                            out = out,
                            statusCode = 200,
                            contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            body = bytes,
                            extraHeaders = mapOf("Content-Disposition" to "attachment; filename=\"CallGeo_Report.xlsx\"")
                        )
                    }
                    else -> {
                        writeResponse(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8))
                    }
                }
            } catch (e: Exception) {
                Log.w("LocalWebServer", "Client handling error: ${e.message}")
            }
        }
    }

    private fun isAuthorized(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        synchronized(activeTokens) {
            return activeTokens.contains(token)
        }
    }

    private fun extractQueryParam(fullPath: String, key: String): String? {
        val q = fullPath.substringAfter("?", "")
        if (q.isEmpty()) return null
        return q.split("&")
            .map { it.split("=") }
            .firstOrNull { it.size == 2 && it[0] == key }
            ?.get(1)
    }

    private fun writeResponse(
        out: OutputStream,
        statusCode: Int,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val statusText = when (statusCode) {
            200 -> "OK"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $statusCode $statusText\r\n")
        sb.append("Content-Type: $contentType\r\n")
        sb.append("Content-Length: ${body.size}\r\n")
        sb.append("Cache-Control: no-store\r\n")
        extraHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun buildDashboardHtml(): String = """<!DOCTYPE html>
<html lang="fa" dir="rtl">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>CallGeo — پنل مدیریت تحت وب</title>
  <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
  <style>
    :root { --bg:#0a1128; --card:#131d3b; --border:#2e3d6b; --cyan:#00e5ff; --green:#10b981; --red:#ef4444; --text:#f8fafc; --muted:#94a3b8; }
    * { box-sizing:border-box; font-family:Tahoma,system-ui,sans-serif; }
    body { margin:0; background:var(--bg); color:var(--text); }
    header { background:#0f172a; padding:16px 24px; border-bottom:1px solid var(--border); display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:12px; }
    .brand { font-size:20px; font-weight:bold; color:var(--cyan); }
    .container { max-width:1280px; margin:0 auto; padding:20px; }
    .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(200px,1fr)); gap:14px; margin-bottom:20px; }
    .card { background:var(--card); border:1px solid var(--border); border-radius:14px; padding:16px; }
    .metric { font-size:26px; font-weight:bold; color:var(--cyan); margin-top:6px; }
    #map { height:380px; border-radius:12px; border:1px solid var(--border); margin-bottom:20px; }
    .toolbar { display:flex; gap:10px; flex-wrap:wrap; margin-bottom:14px; align-items:center; }
    input,select,button { padding:10px 14px; border-radius:10px; border:1px solid var(--border); background:#0f172a; color:var(--text); font-size:13px; }
    button { background:#0077b6; cursor:pointer; font-weight:bold; border:none; }
    button.green { background:var(--green); color:#042f2e; }
    table { width:100%; border-collapse:collapse; font-size:13px; }
    th,td { padding:10px 12px; border-bottom:1px solid var(--border); text-align:right; }
    th { color:var(--cyan); background:#0f172a; }
    .badge { padding:3px 8px; border-radius:6px; font-size:11px; font-weight:bold; }
    .INCOMING { background:rgba(16,185,129,0.2); color:var(--green); }
    .OUTGOING { background:rgba(0,229,255,0.2); color:var(--cyan); }
    .MISSED { background:rgba(239,68,68,0.2); color:var(--red); }
    #authOverlay { position:fixed; inset:0; background:rgba(10,17,40,0.96); display:flex; align-items:center; justify-content:center; z-index:9999; }
    .authBox { background:var(--card); border:1px solid var(--cyan); border-radius:16px; padding:28px; width:340px; text-align:center; }
  </style>
</head>
<body>
  <div id="authOverlay">
    <div class="authBox">
      <h2 style="color:var(--cyan);margin-top:0">احراز هویت دو مرحله‌ای CallGeo</h2>
      <p style="font-size:12px;color:var(--muted)">کد 6 رقمی 2FA یا پین 4 رقمی داخل اپلیکیشن را وارد کنید:</p>
      <input id="authCode" type="password" placeholder="کد تایید یا پین..." style="width:100%;margin-bottom:12px;text-align:center;font-size:18px" />
      <button onclick="login()" style="width:100%">ورود به پنل مدیریت</button>
      <p id="authErr" style="color:var(--red);font-size:12px"></p>
    </div>
  </div>
  <header>
    <div class="brand">CallGeo — کنسول لحظه‌ای مدیریت و موقعیت تماس‌ها</div>
    <div style="display:flex;gap:10px">
      <button class="green" onclick="downloadExcel()">دانلود اکسل (.xlsx)</button>
      <button onclick="refreshAll()">بروزرسانی لحظه‌ای</button>
    </div>
  </header>
  <div class="container">
    <div class="grid">
      <div class="card"><div>کل تماس‌های ثبت‌شده</div><div id="mTotal" class="metric">0</div></div>
      <div class="card"><div>تماس‌های ورودی</div><div id="mIn" class="metric" style="color:var(--green)">0</div></div>
      <div class="card"><div>تماس‌های خروجی</div><div id="mOut" class="metric">0</div></div>
      <div class="card"><div>کاربران زنده دوطرفه</div><div id="mPeers" class="metric" style="color:var(--green)">0</div></div>
      <div class="card" style="border-color:rgba(239,68,68,0.6)"><div>هشدارهای اضطراری SOS</div><div id="mSos" class="metric" style="color:var(--red)">0</div></div>
      <div class="card"><div>کاربران فعال پنل</div><div id="mUsers" class="metric" style="color:#f59e0b">0</div></div>
    </div>
    <div id="sosSection" class="card" style="margin-bottom:20px;border-color:rgba(239,68,68,0.7);display:none">
      <h3 style="margin-top:0;color:var(--red)">🚨 هشدارهای اضطراری SOS و تصاویر دوربین</h3>
      <div id="sosList" style="display:grid;gap:12px"></div>
    </div>
    <div class="card" style="margin-bottom:20px">
      <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;margin-bottom:10px">
        <h3 style="margin:0">نقشه زنده OpenStreetMap موقعیت تماس‌ها، مسیر تردد و کاربران دوطرفه</h3>
        <label style="font-size:12px;cursor:pointer"><input type="checkbox" id="showPaths" checked onchange="renderCalls()" /> نمایش خط مسیر حرکت</label>
      </div>
      <div id="map"></div>
    </div>
    <div class="card" style="margin-bottom:20px">
      <h3 style="margin-top:0">تاریخچه لحظه‌ای تماس‌ها</h3>
      <div class="toolbar">
        <input id="searchBox" placeholder="جستجو شماره، نام، شهر، یادداشت..." oninput="renderCalls()" style="flex:1;min-width:200px" />
        <select id="timeFilter" onchange="renderCalls()">
          <option value="ALL">همه زمان‌ها</option>
          <option value="TODAY">24 ساعت اخیر</option>
          <option value="WEEK">7 روز اخیر</option>
          <option value="MONTH">30 روز اخیر</option>
        </select>
      </div>
      <div style="overflow-x:auto">
        <table><thead><tr><th>مخاطب</th><th>شماره</th><th>نوع</th><th>مدت</th><th>استان / آدرس</th><th>اپراتور</th><th>مختصات</th><th>یادداشت / برچسب</th><th>هش AES/SHA</th></tr></thead><tbody id="callsBody"></tbody></table>
      </div>
    </div>
    <div class="card">
      <h3 style="margin-top:0">مدیریت کاربران و سطح دسترسی (RBAC)</h3>
      <div class="toolbar">
        <input id="uName" placeholder="نام و نام خانوادگی" />
        <input id="uUser" placeholder="نام کاربری" />
        <input id="uPhone" placeholder="شماره تماس" />
        <select id="uRole">
          <option value="SUPER_ADMIN">مدیر کل</option>
          <option value="FLEET_MANAGER">مدیر ناوگان</option>
          <option value="ANALYST">تحلیل‌گر</option>
          <option value="VIEWER">ناظر</option>
        </select>
        <button onclick="addUser()">افزودن کاربر</button>
      </div>
      <div style="overflow-x:auto">
        <table><thead><tr><th>نام</th><th>نام کاربری</th><th>شماره</th><th>نقش</th><th>وضعیت</th><th>عملیات</th></tr></thead><tbody id="usersBody"></tbody></table>
      </div>
    </div>
    <footer style="text-align:center;padding:18px 8px;color:var(--muted);font-size:12px">
      CallGeo • پشتیبانی و ارتباط: <a href="mailto:Aliaghili1353@gmail.com" style="color:var(--cyan);text-decoration:none" dir="ltr">Aliaghili1353@gmail.com</a>
    </footer>
  </div>
  <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
  <script>
    let token = '';
    let allCalls = [];
    let livePeers = [];
    let sosAlerts = [];
    let map = L.map('map').setView([35.6892, 51.3890], 6);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      maxNativeZoom: 19
    }).addTo(map);
    let markersLayer = L.layerGroup().addTo(map);

    async function login() {
      const code = document.getElementById('authCode').value;
      const res = await fetch('/api/auth', { method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({code}) });
      const data = await res.json();
      if (data.ok) {
        token = data.token;
        document.getElementById('authOverlay').style.display = 'none';
        refreshAll();
        setInterval(refreshAll, 5000);
      } else {
        document.getElementById('authErr').textContent = data.error || 'خطا در احراز هویت';
      }
    }

    async function refreshAll() {
      if (!token) return;
      const [cRes, uRes, pRes, sRes] = await Promise.all([
        fetch('/api/calls', { headers:{'X-Auth-Token': token} }),
        fetch('/api/users', { headers:{'X-Auth-Token': token} }),
        fetch('/api/peers', { headers:{'X-Auth-Token': token} }),
        fetch('/api/sos', { headers:{'X-Auth-Token': token} })
      ]);
      if (pRes.ok) { livePeers = await pRes.json(); }
      if (sRes.ok) { sosAlerts = await sRes.json(); renderSosAlerts(); }
      if (cRes.ok) { allCalls = await cRes.json(); renderCalls(); }
      if (uRes.ok) { const users = await uRes.json(); renderUsers(users); }
    }

    function renderSosAlerts() {
      document.getElementById('mSos').textContent = sosAlerts.length;
      const box = document.getElementById('sosSection');
      if (!sosAlerts.length) { box.style.display = 'none'; return; }
      box.style.display = 'block';
      document.getElementById('sosList').innerHTML = sosAlerts.map(a => {
        const imgs = (a.photos || []).map(b => '<img src="data:image/jpeg;base64,'+b+'" style="width:120px;height:120px;object-fit:cover;border-radius:10px;border:1px solid #ef4444" />').join('');
        const dt = new Date(a.timestampMs).toLocaleString('fa-IR');
        return '<div style="background:#0f172a;padding:12px;border-radius:12px;border:1px solid rgba(239,68,68,0.5)">'
          +'<div style="display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px"><b>🚨 '+a.senderName+' ('+a.senderPhone+') → سرپرست: '+a.guardianPhone+'</b><span style="color:#94a3b8;font-size:12px">'+dt+'</span></div>'
          +'<p style="margin:6px 0;font-size:13px">'+a.note+'</p>'
          +'<div style="font-size:12px;color:#10b981;margin-bottom:8px">موقعیت: '+a.address+' (<a href="https://maps.google.com/?q='+a.latitude+','+a.longitude+'" target="_blank" style="color:#00e5ff">باز کردن در نقشه</a>)</div>'
          +'<div style="display:flex;gap:8px;flex-wrap:wrap">'+imgs+'</div></div>';
      }).join('');
    }

    function renderCalls() {
      const q = document.getElementById('searchBox').value.trim().toLowerCase();
      const tf = document.getElementById('timeFilter').value;
      const now = Date.now();
      const limit = tf === 'TODAY' ? now - 86400000 : (tf === 'WEEK' ? now - 7*86400000 : (tf === 'MONTH' ? now - 30*86400000 : 0));
      const list = allCalls.filter(c => c.timestamp >= limit && (!q || (c.callerName+c.phoneNumber+c.locationName+c.province+(c.notes||'')).toLowerCase().includes(q)));
      document.getElementById('mTotal').textContent = list.length;
      document.getElementById('mIn').textContent = list.filter(c => c.callType === 'INCOMING').length;
      document.getElementById('mOut').textContent = list.filter(c => c.callType === 'OUTGOING').length;
      document.getElementById('mPeers').textContent = livePeers.length;
      document.getElementById('callsBody').innerHTML = list.map(c =>
        '<tr><td>'+c.callerName+'</td><td dir="ltr">'+c.phoneNumber+'</td><td><span class="badge '+c.callType+'">'+c.callTypeFa+'</span></td><td>'+c.durationFormatted+'</td><td>'+c.province+' - '+c.locationName+'</td><td>'+c.operatorName+'</td><td dir="ltr">'+c.latitude.toFixed(4)+', '+c.longitude.toFixed(4)+'</td><td>'+(c.notes||'-')+'</td><td style="font-size:10px">'+c.securityHash.slice(0,12)+'...</td></tr>'
      ).join('');
      markersLayer.clearLayers();
      const pts = [];
      list.forEach(c => {
        if (c.latitude && c.longitude) {
          pts.push([c.latitude, c.longitude]);
          L.marker([c.latitude, c.longitude]).addTo(markersLayer).bindPopup('<b>'+c.callerName+'</b><br/>'+c.phoneNumber+'<br/>'+c.locationName+(c.notes?'<br/><i>'+c.notes+'</i>':''));
        }
      });
      if (document.getElementById('showPaths').checked && pts.length >= 2) {
        L.polyline(pts, { color: '#f59e0b', weight: 3, opacity: 0.75 }).addTo(markersLayer);
      }
      livePeers.forEach(p => {
        if (p.latitude && p.longitude) {
          L.circleMarker([p.latitude, p.longitude], { radius: 9, color: '#10b981', fillColor: '#10b981', fillOpacity: 0.85 })
            .addTo(markersLayer)
            .bindPopup('<b>موقعیت زنده دوطرفه: '+(p.displayName||p.phoneNumber)+'</b><br/>'+p.phoneNumber+'<br/>'+p.address);
        }
      });
      sosAlerts.forEach(a => {
        if (a.latitude && a.longitude) {
          L.circleMarker([a.latitude, a.longitude], { radius: 11, color: '#ef4444', fillColor: '#ef4444', fillOpacity: 0.9 })
            .addTo(markersLayer)
            .bindPopup('<b style="color:red">🚨 هشدار SOS: '+a.senderName+'</b><br/>'+a.senderPhone+'<br/>'+a.address);
        }
      });
    }

    function renderUsers(users) {
      document.getElementById('mUsers').textContent = users.filter(u => u.active).length;
      document.getElementById('usersBody').innerHTML = users.map(u =>
        '<tr><td>'+u.fullName+'</td><td>@'+u.username+'</td><td dir="ltr">'+u.phoneNumber+'</td><td>'+u.roleFa+'</td><td>'+(u.active?'فعال':'غیرفعال')+'</td><td><button onclick="toggleUser(\''+u.id+'\')">تغییر وضعیت</button></td></tr>'
      ).join('');
    }

    async function addUser() {
      const payload = {
        fullName: document.getElementById('uName').value,
        username: document.getElementById('uUser').value,
        phoneNumber: document.getElementById('uPhone').value,
        role: document.getElementById('uRole').value
      };
      await fetch('/api/users', { method:'POST', headers:{'Content-Type':'application/json','X-Auth-Token':token}, body:JSON.stringify(payload) });
      refreshAll();
    }

    async function toggleUser(id) {
      await fetch('/api/users/toggle', { method:'POST', headers:{'Content-Type':'application/json','X-Auth-Token':token}, body:JSON.stringify({id}) });
      refreshAll();
    }

    function downloadExcel() {
      if (!token) return;
      window.open('/api/export.xlsx?token=' + encodeURIComponent(token), '_blank');
    }
  </script>
</body>
</html>"""
}

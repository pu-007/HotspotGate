package com.hotspotgate.app.hotspot

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.core.SystemBridge
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.LanAccess
import com.hotspotgate.app.data.LanDomainRules
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.RateSample
import com.hotspotgate.app.data.SettingsRepository
import com.hotspotgate.app.data.TrafficSnapshot
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.data.db.DeviceUsage
import com.hotspotgate.app.discovery.DeviceRegistry
import com.hotspotgate.app.discovery.DhcpSniffer
import com.hotspotgate.app.discovery.MdnsListener
import com.hotspotgate.app.lan.LanAccessStatus
import com.hotspotgate.app.lan.LanDomainService
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimActionResult
import com.hotspotgate.app.sim.SimManager
import com.hotspotgate.app.web.WebAuth
import com.hotspotgate.app.web.WebCredentials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 全局唯一的热点状态机。
 *
 * App 界面、前台服务和 Web 后台读的都是这里的 [state]，保证三边永远看到同一份数据。
 *
 * 状态由几条互不等待的循环分头维护：
 * - **热点循环**：网卡、设备、流量、固定域名，按配置的间隔（默认 2 秒）跑；
 * - **SIM 循环**：信号、制式、按卡用量，五秒一轮。dumpsys 慢，单独一条 root 通道，不拖累上面那条。
 *
 * 多条循环同时写状态，所以**一律用 [MutableStateFlow.update] 只改自己负责的字段**。
 * 以前是「开头读一份、结尾整份写回去」，SIM 循环刚读到的卡片会被热点循环拿旧快照冲掉，
 * 正在开热点时的「切换中」也会被采样顺手清成 false。
 */
object HotspotManager {

    /** 保活重试的最小/最大间隔，失败时按指数退避，避免热点起不来时疯狂重试。 */
    private const val RETRY_MIN_MS = 5_000L
    private const val RETRY_MAX_MS = 120_000L

    /** 速率平滑系数：越大越跟手，越小越平稳。 */
    private const val SMOOTHING_ALPHA = 0.45
    /** 低于这个残留值就直接归零，避免空闲时留个衰减不完的小尾巴。 */
    private const val IDLE_FLOOR_BYTES = 1024.0

    /** 实时波形保留多少个点。两秒一个，三分钟。 */
    private const val RATE_HISTORY_SIZE = 90

    /** SIM 循环的间隔。信号和用量都不需要秒级刷新。 */
    private const val SIM_REFRESH_MS = 5_000L

    /** 今日流量多久回数据库校准一次，中间靠每轮增量往上加。 */
    private const val TODAY_SYNC_MS = 60_000L

    private val _state = MutableStateFlow(GateState())
    val state: StateFlow<GateState> = _state.asStateFlow()

    private val actionMutex = Mutex()
    private val clientTracker = ClientTracker()
    private val trafficTracker = TrafficTracker()
    private val lanDomain = LanDomainService()

    /**
     * 收尾专用的作用域。服务销毁时它的作用域已经被取消了，
     * 撤防火墙规则这种事要是跟着一起被取消，规则就留在系统里了。
     */
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var appContext: Context
    private lateinit var settings: SettingsRepository
    private lateinit var registry: DeviceRegistry
    private lateinit var history: TrafficHistory
    private lateinit var sims: SimManager
    private var mdns: MdnsListener? = null
    private var dhcp: DhcpSniffer? = null

    private var scope: CoroutineScope? = null
    private var hotspotJob: Job? = null
    private var simJob: Job? = null
    private var importJob: Job? = null
    @Volatile private var importedReservations = false
    private var nextImportAttempt = 0L

    private var retryDelayMs = RETRY_MIN_MS
    private var nextRetryAt = 0L
    private var initialized = false

    /** 上一轮的累计值与采样时刻，用来算增量和速率。热点重开时清零。 */
    private var lastTotalRx = 0L
    private var lastTotalTx = 0L
    private var lastSampleAt = 0L
    private val lastPerClient = mutableMapOf<String, ClientTraffic>()

    /**
     * 平滑后的速率。
     *
     * 瞬时速率是拿几秒内的增量除以时间算出来的，天然抖得厉害：同样在看视频，
     * 采样点落在缓冲的爆发期还是空闲期，能差出一个数量级。直接显示就是数字乱跳。
     * 这里做指数移动平均，让**数值本身**稳下来，而不是靠界面上的补间动画去掩盖。
     */
    private var smoothedRxRate = 0.0
    private var smoothedTxRate = 0.0

    /** 实时波形的数据。只在热点循环里读写，不需要加锁。 */
    private val rateBuffer = ArrayDeque<RateSample>(RATE_HISTORY_SIZE + 1)

    /** 今日流量：数据库校准 + 每轮增量。 */
    private var todayStart = 0L
    private var todayRx = 0L
    private var todayTx = 0L
    private var todaySyncedAt = 0L

    /** 一轮采样算出来的增量与速率。 */
    private data class SampleDeltas(
        val deltaRx: Long,
        val deltaTx: Long,
        val rxRate: Long,
        val txRate: Long,
        val perDevice: List<UsageDelta>,
        /** mac -> (下行速率, 上行速率)，字节/秒。 */
        val deviceRates: Map<String, Pair<Long, Long>>,
    )

    /** 设备档案（含用户改的名字和标签），供界面与 Web 读取。 */
    val deviceRegistry: DeviceRegistry get() = registry
    val trafficHistory: TrafficHistory get() = history
    val simManager: SimManager get() = sims

    /** 配置流。界面的深浅色要在服务起来之前就知道，所以直接从 DataStore 订阅。 */
    val configFlow: Flow<HotspotConfig> get() = settings.configFlow

    /**
     * 初始化。
     *
     * Application 启动时先调用一次（[serviceScope] 传 null）把数据层准备好，
     * 这样界面在服务尚未起来时也能读配置；前台服务启动后再补上自己的生命周期作用域。
     */
    fun initialize(context: Context, serviceScope: CoroutineScope? = null) {
        appContext = context.applicationContext
        if (!initialized) {
            // 桥接 dex 要从 assets 里取，得先把 Context 交给它
            SystemBridge.attach(appContext)
            settings = SettingsRepository(appContext)
            history = TrafficHistory(appContext)
            sims = SimManager(appContext)
            initialized = true
        }
        if (serviceScope != null) {
            scope = serviceScope
            if (!::registry.isInitialized) {
                registry = DeviceRegistry(appContext, serviceScope)
            }
        }
    }

    fun isReady(): Boolean = initialized && ::registry.isInitialized

    /**
     * 记下前台服务的启动时刻，供界面显示「已运行多久」。
     *
     * 由服务的 onCreate 调用：服务被系统杀掉重建时会再走一次，运行时长随之归零，
     * 这个归零本身就是有用的信息——它说明服务没能一直活着。
     */
    fun markServiceStarted() {
        _state.update {
            it.copy(status = it.status.copy(serviceStartedElapsed = SystemClock.elapsedRealtime()))
        }
    }

    suspend fun currentConfig(): HotspotConfig = settings.current()

    /** 启动两条采集循环。重复调用是安全的。 */
    fun startMonitoring() {
        val activeScope = scope ?: return
        if (hotspotJob?.isActive == true) return

        hotspotJob = activeScope.launch(Dispatchers.IO) {
            if (settings.claimOnce("repair_device_usage_v1")) {
                runCatching { history.repairInflatedDeviceUsage() }
                    .onFailure { Logx.w("修正历史设备流量失败", it) }
            }
            val config = settings.current()
            val rootAvailable = RootShell.isAvailable()
            _state.update {
                it.copy(config = config, status = it.status.copy(rootAvailable = rootAvailable))
            }

            while (isActive) {
                val startedAt = SystemClock.elapsedRealtime()
                refreshBatteryStatus()
                val current = settings.current()
                runCatching { refreshHotspot(current) }
                    .onFailure { Logx.w("热点状态刷新失败", it) }
                // 间隔从上一轮开始算，而不是从结束算：采样本身花掉的时间不该把节奏拖慢
                val spent = SystemClock.elapsedRealtime() - startedAt
                val interval = current.refreshIntervalMs.coerceIn(1_000L, 30_000L)
                delay((interval - spent).coerceAtLeast(300L))
            }
        }

        simJob = activeScope.launch(Dispatchers.IO) {
            while (isActive) {
                // SIM 用量与热点开不开无关：手机自己用掉的流量同样要计入配额
                runCatching { refreshSims() }
                    .onFailure { Logx.w("SIM 状态刷新失败", it) }
                delay(SIM_REFRESH_MS)
            }
        }
    }

    /** 用系统 sticky 电池广播更新状态，不需要额外权限，也不依赖 root。 */
    private fun refreshBatteryStatus() {
        val context = appContext ?: return
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) {
            Logx.w("读取系统电池状态失败：电量广播字段无效")
            return
        }
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val percent = (level * 100 / scale).coerceIn(0, 100)
        _state.update {
            it.copy(status = it.status.copy(
                batteryPercent = percent,
                batteryCharging = charging,
                batteryPlugged = plugged,
            ))
        }
    }

    fun stopMonitoring() {
        hotspotJob?.cancel()
        simJob?.cancel()
        hotspotJob = null
        simJob = null
        stopDiscovery()
        // 防火墙规则和计数链都得撤干净，见 cleanupScope 的说明
        cleanupScope.launch {
            runCatching { lanDomain.shutdown() }
            runCatching { trafficTracker.cleanup() }
        }
    }

    /** 单轮刷新：读状态 → 读设备 → 读流量 → 记历史 → 固定域名 → 必要时保活。 */
    private suspend fun refreshHotspot(config: HotspotConfig) {
        // 拿不到 root 时整轮都跳过：所有采集都要走 su，硬试只会让 Magisk 反复弹授权框。
        // 这里不写 error——界面上已经有一条专门的「没有 root 权限」提示，再报一次就成了重复。
        if (RootShell.isBackingOff()) {
            _state.update { it.copy(config = config, status = it.status.copy(rootAvailable = false)) }
            return
        }

        val hint = config.lastApInterface.takeIf { it.isNotBlank() }
        val address = HotspotController.readApAddress(hint)

        if (address == null) {
            handleHotspotDown(config)
            return
        }

        if (address.interfaceName != config.lastApInterface) {
            settings.update { it.copy(lastApInterface = address.interfaceName) }
        }

        // 从「关」变「开」时重置统计基线
        if (!_state.value.status.enabled) {
            clientTracker.reset()
            trafficTracker.reset()
            resetDeltaBaseline()
        }
        ensureDiscovery(address.interfaceName)

        val clients = clientTracker.scan(address.interfaceName, address.ipv4, address.prefixLength)
        registry.syncClients(clients)

        val traffic = trafficTracker.readTotals(address.interfaceName)
        val perClient = trafficTracker.readPerClient(
            clientIps = clients.map { it.ip },
            sessionTotal = traffic.totalRx + traffic.totalTx,
        )
        val usable = trafficTracker.isPerClientUsable()

        val sample = computeDeltas(traffic, clients, perClient)

        val profiles = registry.snapshot()
        val elapsed = SystemClock.elapsedRealtime()
        if (address.interfaceName == "ap0" && address.ipv4 == "192.168.104.95" && address.prefixLength == 24 &&
            !importedReservations && importJob?.isActive != true && elapsed >= nextImportAttempt
        ) {
            nextImportAttempt = elapsed + 60_000L
            importJob = scope?.launch(Dispatchers.IO) {
                importedReservations = DhcpReservationClient.importRecent(appContext, clients, profiles.values)
            }
        }
        val enriched = clients.map { client ->
            val counter = perClient[client.ip]
            val profile = client.mac?.let { profiles[it] }
            val rates = client.mac?.let { sample.deviceRates[it] }
            client.copy(
                name = profile?.displayName ?: client.name,
                // 连接时长以档案为准：内存里的起点在应用重启后就没了
                firstSeenAt = profile?.sessionStartAt?.takeIf { it in 1 until client.firstSeenAt } ?: client.firstSeenAt,
                rxBytes = counter?.rx ?: 0L,
                txBytes = counter?.tx ?: 0L,
                rxRate = rates?.first ?: 0L,
                txRate = rates?.second ?: 0L,
                trafficAvailable = usable && counter != null,
                kind = profile?.kind ?: client.kind,
                kindEvidence = profile?.kindEvidence,
                modelIdentifier = profile?.modelIdentifier,
                tags = profile?.tagList ?: emptyList(),
                groupName = profile?.groupName,
                lifetimeRxBytes = profile?.totalRxBytes ?: 0L,
                lifetimeTxBytes = profile?.totalTxBytes ?: 0L,
            )
        }

        persistSample(sample)
        updateToday(sample.deltaRx, sample.deltaTx)
        recordRate(sample.rxRate, sample.txRate)
        val access = syncLanDomain(address, config)

        retryDelayMs = RETRY_MIN_MS
        val rates = rateBuffer.toList()
        _state.update {
            it.copy(
                status = it.status.copy(
                    enabled = true,
                    ssid = config.ssid,
                    gatewayIpv4 = address.ipv4,
                    prefixLength = address.prefixLength,
                    interfaceName = address.interfaceName,
                    clientCount = enriched.size,
                    rootAvailable = true,
                    error = null,
                ),
                config = config,
                clients = enriched,
                traffic = traffic.copy(
                    rxRate = sample.rxRate,
                    txRate = sample.txRate,
                    todayRx = todayRx,
                    todayTx = todayTx,
                    perClientAvailable = usable,
                ),
                rateHistory = rates,
                access = access,
            )
        }
    }

    /**
     * 算出本轮的增量与实时速率。
     *
     * 速率用真实经过的时间来除，而不是拿配置里的刷新间隔——轮询本身会被 root 命令、
     * 系统调度拖慢，用标称值算出来的速率会偏高。
     */
    private fun computeDeltas(
        traffic: TrafficSnapshot,
        clients: List<ClientDevice>,
        perClient: Map<String, ClientTraffic>,
    ): SampleDeltas {
        val now = System.currentTimeMillis()
        val hasBaseline = lastSampleAt > 0 && lastTotalRx > 0
        val elapsedMs = (now - lastSampleAt).coerceAtLeast(1L)

        // 网卡重建时计数器归零，这一轮不能把累计值当增量
        val deltaRx = if (hasBaseline) (traffic.totalRx - lastTotalRx).coerceAtLeast(0) else 0
        val deltaTx = if (hasBaseline) (traffic.totalTx - lastTotalTx).coerceAtLeast(0) else 0

        lastTotalRx = traffic.totalRx
        lastTotalTx = traffic.totalTx
        lastSampleAt = now

        val perDevice = ArrayList<UsageDelta>(clients.size)
        val rates = HashMap<String, Pair<Long, Long>>(clients.size)

        clients.forEach { client ->
            val mac = client.mac ?: return@forEach
            val current = perClient[client.ip] ?: return@forEach
            // 计数规则是按 IP 建的，基线也得按「设备 + IP」记：设备换了 IP，
            // 新 IP 那条规则的读数跟旧的毫无关系，拿来相减只会得到一个凭空冒出来的大数
            val key = "$mac@${client.ip}"
            val previous = lastPerClient[key]
            lastPerClient[key] = current
            if (previous == null) return@forEach

            // 再兜一道底：一台设备一轮用掉的，不可能比整个热点这一轮转发的还多
            val rx = (current.rx - previous.rx).coerceIn(0, if (hasBaseline) deltaRx else 0)
            val tx = (current.tx - previous.tx).coerceIn(0, if (hasBaseline) deltaTx else 0)
            rates[mac] = perSecond(rx, elapsedMs) to perSecond(tx, elapsedMs)
            if (rx > 0 || tx > 0) perDevice.add(UsageDelta(mac, rx, tx))
        }

        return SampleDeltas(
            deltaRx = deltaRx,
            deltaTx = deltaTx,
            rxRate = smooth(::smoothedRxRate, perSecond(deltaRx, elapsedMs), hasBaseline),
            txRate = smooth(::smoothedTxRate, perSecond(deltaTx, elapsedMs), hasBaseline),
            perDevice = perDevice,
            deviceRates = rates,
        )
    }

    /**
     * 指数移动平均。
     *
     * [SMOOTHING_ALPHA] 取 0.45：新采样占主导，所以真开始下载时数字很快就跟上来，
     * 但又保留一半旧值把毛刺压平。彻底空闲时直接归零，免得慢慢衰减出个
     * 「明明没在用却显示 3 KB/s」的尾巴。
     */
    private fun smooth(
        state: kotlin.reflect.KMutableProperty0<Double>,
        instant: Long,
        hasBaseline: Boolean,
    ): Long {
        if (!hasBaseline) {
            state.set(0.0)
            return 0
        }
        val next = if (instant <= 0 && state.get() < IDLE_FLOOR_BYTES) {
            0.0
        } else {
            SMOOTHING_ALPHA * instant + (1 - SMOOTHING_ALPHA) * state.get()
        }
        state.set(next)
        return next.toLong()
    }

    private fun perSecond(bytes: Long, elapsedMs: Long): Long =
        if (elapsedMs <= 0) 0 else bytes * 1000 / elapsedMs

    /** 把本轮增量写进时序库，并累加到设备档案。 */
    private suspend fun persistSample(sample: SampleDeltas) {
        sample.perDevice.forEach { delta ->
            runCatching { registry.addUsage(delta.mac, delta.rx, delta.tx) }
        }
        runCatching { history.record(sample.deltaRx, sample.deltaTx, sample.perDevice) }
            .onFailure { Logx.w("写入流量历史失败", it) }
    }

    /**
     * 推进今日流量。
     *
     * 每轮都查库太浪费，只靠内存累加又会在应用重启后从零开始——
     * 所以定期从库里校准，中间用本轮增量往上加。跨过零点时立刻重新校准。
     */
    private suspend fun updateToday(deltaRx: Long, deltaTx: Long) {
        val now = System.currentTimeMillis()
        val start = TrafficHistory.startOfToday(now)
        if (start != todayStart || now - todaySyncedAt >= TODAY_SYNC_MS) {
            runCatching { history.today() }
                .onSuccess {
                    todayRx = it.rxBytes
                    todayTx = it.txBytes
                    todayStart = start
                    todaySyncedAt = now
                }
                .onFailure { Logx.w("读取今日流量失败", it) }
        } else {
            todayRx += deltaRx
            todayTx += deltaTx
        }
    }

    private fun recordRate(rx: Long, tx: Long) {
        rateBuffer.addLast(RateSample(System.currentTimeMillis(), rx, tx))
        while (rateBuffer.size > RATE_HISTORY_SIZE) rateBuffer.removeFirst()
    }

    private fun resetDeltaBaseline() {
        lastTotalRx = 0L
        lastTotalTx = 0L
        lastSampleAt = 0L
        lastPerClient.clear()
        smoothedRxRate = 0.0
        smoothedTxRate = 0.0
        rateBuffer.clear()
    }

    /** 让固定域名跟上当前的网卡和网关。 */
    private suspend fun syncLanDomain(address: ApAddress?, config: HotspotConfig): LanAccess {
        val domain = config.lanDomain
        val target = if (
            address != null && config.lanDomainEnabled && LanDomainRules.validate(domain) == null
        ) {
            LanDomainService.Target(address.interfaceName, address.ipv4, address.prefixLength, domain)
        } else {
            null
        }
        val result = runCatching { lanDomain.sync(target) }
            .getOrElse { LanAccessStatus(active = false, error = it.message ?: "固定域名出错") }
        return LanAccess(
            domain = domain,
            enabled = config.lanDomainEnabled,
            active = result.active,
            error = result.error,
        )
    }

    /** 热点起来后才开始被动监听，热点关了就停，不浪费电。 */
    private fun ensureDiscovery(interfaceName: String) {
        if (scope == null) return
        if (mdns == null) {
            mdns = MdnsListener(appContext) { hint -> registry.submitMdns(hint) }
        }
        if (dhcp == null) {
            dhcp = DhcpSniffer { hint -> registry.submitDhcp(hint) }
        }
        mdns?.start(interfaceName)
        dhcp?.start(interfaceName)
    }

    private fun stopDiscovery() {
        mdns?.stop()
        dhcp?.stop()
    }

    /** 热点当前是关的：更新状态，必要时按退避策略重新拉起。 */
    private suspend fun handleHotspotDown(config: HotspotConfig) {
        if (_state.value.status.enabled) {
            Logx.w("检测到热点已关闭")
            trafficTracker.cleanup()
            clientTracker.reset()
            resetDeltaBaseline()
            stopDiscovery()
        }
        // 热点关着，今天已经用掉的量照样要显示
        updateToday(0, 0)
        val access = syncLanDomain(null, config)

        _state.update {
            it.copy(
                status = it.status.copy(
                    enabled = false,
                    gatewayIpv4 = null,
                    interfaceName = null,
                    clientCount = 0,
                ),
                config = config,
                clients = emptyList(),
                traffic = TrafficSnapshot(
                    todayRx = todayRx,
                    todayTx = todayTx,
                    capturedAt = System.currentTimeMillis(),
                ),
                rateHistory = emptyList(),
                access = access,
            )
        }

        // 必须重新读一次配置，不能用轮询开头那份快照：用户很可能就是在这一轮里点的「关闭热点」，
        // 拿旧快照会读到 desiredHotspotOn=true，把用户刚关掉的热点又拉起来。
        val latest = settings.current()
        val shouldRevive = latest.keepHotspotAlive &&
            latest.desiredHotspotOn &&
            _state.value.status.rootAvailable
        if (!shouldRevive) return

        val now = System.currentTimeMillis()
        if (now < nextRetryAt) return

        Logx.i("保活：尝试重新开启热点")
        val result = enableHotspot(markDesired = false)
        if (result is HotspotActionResult.Failure) {
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(RETRY_MAX_MS)
            nextRetryAt = System.currentTimeMillis() + retryDelayMs
            Logx.w("保活失败：${result.reason}，${retryDelayMs / 1000}s 后重试")
        } else {
            retryDelayMs = RETRY_MIN_MS
            nextRetryAt = 0L
        }
    }

    /**
     * 开启热点。
     *
     * @param markDesired 是否把「用户希望热点开着」记为 true。保活内部重试时传 false，
     *                    以免覆盖用户的真实意图。
     */
    suspend fun enableHotspot(markDesired: Boolean = true): HotspotActionResult =
        actionMutex.withLock {
            val config = settings.current()
            config.validate()?.let { return@withLock HotspotActionResult.Failure(it) }

            setBusy(true)
            try {
                applyOffloadPreference(config)
                val result = HotspotController.start(config)
                if (result is HotspotActionResult.Success) {
                    clientTracker.reset()
                    trafficTracker.reset()
                    resetDeltaBaseline()
                    settings.update {
                        it.copy(
                            lastApInterface = result.interfaceName ?: it.lastApInterface,
                            desiredHotspotOn = if (markDesired) true else it.desiredHotspotOn,
                        )
                    }
                    nextRetryAt = 0L
                    retryDelayMs = RETRY_MIN_MS
                    _state.update { it.copy(status = it.status.copy(error = null)) }
                } else if (result is HotspotActionResult.Failure) {
                    _state.update { it.copy(status = it.status.copy(error = result.reason)) }
                }
                result
            } finally {
                setBusy(false)
            }
        }

    /**
     * 关闭热点。调用方**必须**已经做过二次确认（需求 F-14）。
     */
    suspend fun disableHotspot(): HotspotActionResult = actionMutex.withLock {
        setBusy(true)
        try {
            // 先落盘「用户不想要热点」再执行关闭：反过来的话，stop() 期间并发的保活轮询
            // 会读到还没更新的意图，转头又把热点开起来。
            settings.update { it.copy(desiredHotspotOn = false) }
            stopDiscovery()
            trafficTracker.cleanup()
            val result = HotspotController.stop()
            if (result is HotspotActionResult.Success) {
                clientTracker.reset()
                trafficTracker.reset()
                resetDeltaBaseline()
                _state.update {
                    it.copy(
                        status = it.status.copy(
                            enabled = false,
                            gatewayIpv4 = null,
                            clientCount = 0,
                            error = null,
                        ),
                        clients = emptyList(),
                        rateHistory = emptyList(),
                    )
                }
            } else if (result is HotspotActionResult.Failure) {
                _state.update { it.copy(status = it.status.copy(error = result.reason)) }
            }
            result
        } finally {
            setBusy(false)
        }
    }

    /**
     * 保存配置。[restartHotspot] 为 true 时立即用新配置重启热点（需求 F-15）。
     *
     * 只有热点参数（SSID / 密码 / 加密 / 频段）需要重启；开关类的设置走 [updateSettings]，即时生效。
     */
    suspend fun saveConfig(config: HotspotConfig, restartHotspot: Boolean): HotspotActionResult {
        config.validate()?.let { return HotspotActionResult.Failure(it) }
        val previous = settings.current()
        settings.update { config }
        _state.update { it.copy(config = config) }
        if (config.preciseClientTraffic != previous.preciseClientTraffic) applyOffloadPreference(config)

        if (!restartHotspot) return HotspotActionResult.Success(null)
        return restartHotspot()
    }

    /** 按当前配置重开热点。所有设备会断开重连，调用方要先确认过。 */
    suspend fun restartHotspot(): HotspotActionResult {
        if (_state.value.status.enabled) {
            HotspotController.stop()
            delay(1_200)
        }
        return enableHotspot()
    }

    /**
     * 改一项或几项**不需要重启热点**的设置，立刻生效。
     *
     * 热点参数在这里被强制保持原样：它们改了必须重开热点，得走 [saveConfig] 那条要确认的路。
     */
    suspend fun updateSettings(transform: (HotspotConfig) -> HotspotConfig): HotspotActionResult {
        val before = settings.current()
        val after = transform(before).copy(
            ssid = before.ssid,
            password = before.password,
            security = before.security,
            band = before.band,
            webAuthEnabled = before.webAuthEnabled,
            webAuthUsername = before.webAuthUsername,
            webAuthSalt = before.webAuthSalt,
            webAuthHash = before.webAuthHash,
        )
        after.validate()?.let { return HotspotActionResult.Failure(it) }
        if (after == before) return HotspotActionResult.Success(null)

        settings.update { after }
        _state.update {
            it.copy(
                config = after,
                // 先把用户的意愿反映出来，实际生效与否等下一轮热点循环回报
                access = it.access.copy(
                    domain = after.lanDomain,
                    enabled = after.lanDomainEnabled,
                    active = it.access.active && after.lanDomain == before.lanDomain && after.lanDomainEnabled,
                ),
            )
        }
        if (after.preciseClientTraffic != before.preciseClientTraffic) applyOffloadPreference(after)
        return HotspotActionResult.Success(null)
    }

    /** 开关固定域名、或者换一个域名。 */
    suspend fun setLanDomain(enabled: Boolean?, domain: String?): HotspotActionResult {
        val normalized = domain?.let(LanDomainRules::normalize)
        normalized?.let { LanDomainRules.validate(it) }?.let { return HotspotActionResult.Failure(it) }
        return updateSettings {
            it.copy(
                lanDomainEnabled = enabled ?: it.lanDomainEnabled,
                lanDomain = normalized ?: it.lanDomain,
            )
        }
    }

    /** 刷新 root 可用性，供界面上的「重试」按钮调用。用户主动点的，跳过退避立即重试。 */
    suspend fun refreshRootState(): Boolean = withContext(Dispatchers.IO) {
        val available = RootShell.isAvailable(force = true)
        _state.update { it.copy(status = it.status.copy(rootAvailable = available)) }
        available
    }

    fun updateWebServerState(running: Boolean, error: String?) {
        _state.update { it.copy(webServerRunning = running, webServerError = error) }
    }

    /**
     * 由前台服务注入：改了 Web 凭据后要让所有已登录的浏览器立刻掉线。
     * 用回调而不是直接持有 WebServerController，免得 hotspot 包反过来依赖 web 包。
     */
    private var webSessionRevoker: (() -> Unit)? = null

    fun registerWebSessionRevoker(block: () -> Unit) {
        webSessionRevoker = block
    }

    /**
     * 设置 Web 后台的登录凭据。
     *
     * [password] 传 null 表示不动密码——改用户名或只是开关一下时不必重输。
     * 但**从未设过密码就想启用**是不行的，那等于开了一把没有钥匙的锁。
     *
     * 任何一次改动都会踢掉全部已登录会话：密码换了而旧 Cookie 还能用，
     * 那这次「改密码」就没有真正生效。
     */
    suspend fun updateWebAuth(
        enabled: Boolean,
        username: String,
        password: String?,
    ): HotspotActionResult {
        val current = settings.current()
        val name = username.trim()

        if (enabled) {
            if (name.isEmpty()) return HotspotActionResult.Failure("用户名不能为空")
            if (password == null && current.webAuthHash.isEmpty()) {
                return HotspotActionResult.Failure("请先设置一个密码")
            }
            if (password != null && password.length < MIN_WEB_PASSWORD) {
                return HotspotActionResult.Failure("密码至少 $MIN_WEB_PASSWORD 位")
            }
        }

        val credentials = when {
            password != null -> WebAuth.buildCredentials(name, password)
            else -> WebCredentials(
                enabled = enabled,
                username = name,
                salt = current.webAuthSalt,
                hash = current.webAuthHash,
            )
        }

        settings.update {
            it.copy(
                webAuthEnabled = enabled,
                webAuthUsername = credentials.username.ifEmpty { name },
                webAuthSalt = credentials.salt,
                webAuthHash = credentials.hash,
            )
        }
        val saved = settings.current()
        _state.update { it.copy(config = saved) }
        webSessionRevoker?.invoke()
        Logx.i(if (enabled) "Web 后台访问控制已开启（用户 $name）" else "Web 后台访问控制已关闭")
        return HotspotActionResult.Success(null)
    }

    fun clearError() {
        _state.update { it.copy(status = it.status.copy(error = null)) }
    }

    /**
     * 设备档案的读写入口，Web 与界面共用。
     *
     * 每次写完都立刻把新档案灌回 [state]：否则界面要等下一轮轮询才看到改动，点完保存像是没生效。
     */
    suspend fun renameDevice(mac: String, nickname: String?) {
        registry.rename(mac, nickname)
        syncProfilesIntoState()
    }

    suspend fun setDeviceTags(mac: String, tags: List<String>) {
        registry.setTags(mac, tags)
        syncProfilesIntoState()
    }

    suspend fun setDeviceGroup(mac: String, group: String?) {
        registry.setGroup(mac, group)
        syncProfilesIntoState()
    }

    suspend fun dhcpReservation(mac: String): DhcpReservationLookup =
        DhcpReservationClient.lookup(appContext, mac)

    suspend fun setDhcpReservation(mac: String, ip: String?): HotspotActionResult {
        if (ip != null && _state.value.clients.any { it.ip == ip.trim() && !it.mac.equals(mac, true) }) {
            return HotspotActionResult.Failure("该地址正由其他在线设备使用")
        }
        return DhcpReservationClient.save(appContext, mac, ip)
    }

    /**
     * 忘掉一台设备：档案和它的流量历史一起删。
     *
     * 在线的设备不让删——删了下一轮扫描又会立刻建出一份新档案，等于什么都没做，
     * 还把用户起的名字弄丢了。
     */
    suspend fun forgetDevice(mac: String): HotspotActionResult {
        val normalized = mac.lowercase()
        if (_state.value.clients.any { it.mac == normalized }) {
            return HotspotActionResult.Failure("这台设备还连着，断开后才能忘记")
        }
        registry.forget(normalized)
        runCatching { history.forgetDevice(normalized) }
        return HotspotActionResult.Success(null)
    }

    /** 把设备档案里的名字/标签/分组重新映射到当前在线列表上。 */
    private suspend fun syncProfilesIntoState() {
        if (_state.value.clients.isEmpty()) return
        val profiles = registry.snapshot()
        _state.update { current ->
            current.copy(
                clients = current.clients.map { client ->
                    val profile = client.mac?.let { profiles[it] } ?: return@map client
                    client.copy(
                        name = profile.displayName,
                        kind = profile.kind,
                        kindEvidence = profile.kindEvidence,
                        modelIdentifier = profile.modelIdentifier,
                        tags = profile.tagList,
                        groupName = profile.groupName,
                    )
                }
            )
        }
    }

    suspend fun deviceGroups(): List<String> = registry.groups()
    suspend fun deviceProfiles(): Map<String, DeviceProfile> = registry.snapshot()

    /** 全部设备档案（含离线），最近在线的排前面。 */
    suspend fun allDevices(): List<DeviceProfile> =
        registry.snapshot().values.sortedByDescending { it.lastSeenAt }

    /** 画图用的流量序列。 */
    suspend fun trafficChart(range: ChartRange, mac: String? = null): ChartSeries =
        history.chart(range, mac?.lowercase())

    /** 某个范围内各设备的用量排行。 */
    suspend fun deviceUsage(range: ChartRange): List<DeviceUsage> = history.usage(range)

    /**
     * 按用户偏好开关 tethering 硬件加速。
     * 关掉它，转发流量才会经过 netfilter，分设备统计才有数。
     */
    private suspend fun applyOffloadPreference(config: HotspotConfig) {
        val value = if (config.preciseClientTraffic) 1 else 0
        runCatching {
            RootShell.exec("settings put global tether_offload_disabled $value 2>/dev/null")
        }
    }

    private fun setBusy(busy: Boolean) {
        _state.update { it.copy(status = it.status.copy(busy = busy)) }
    }

    /** 刷新 SIM 卡状态并写入 [state]。 */
    private suspend fun refreshSims() {
        if (RootShell.isBackingOff()) return
        val breached = sims.refresh()
        val cards = sims.cards
        _state.update { it.copy(sims = cards) }
        breached.forEach { Logx.w("SIM ${it.subId}（${it.carrierName}）已达流量上限并断网") }
    }

    /** SIM 卡管控入口，供界面与 Web 调用。改完立刻回读，界面不用等下一轮。 */
    suspend fun setSimDataEnabled(subId: Int, enabled: Boolean): SimActionResult =
        sims.setDataEnabled(subId, enabled).also { refreshSimsNow() }

    suspend fun setSimPreference(
        subId: Int,
        slotIndex: Int,
        preference: NetworkPreference,
    ): SimActionResult = sims.setPreference(subId, slotIndex, preference).also { refreshSimsNow() }

    suspend fun setDefaultDataSim(subId: Int): SimActionResult =
        sims.setDefaultData(subId).also { refreshSimsNow() }

    suspend fun updateSimQuota(
        subId: Int,
        enabled: Boolean? = null,
        limitBytes: Long? = null,
        period: QuotaPeriod? = null,
        resetDay: Int? = null,
    ) {
        sims.updateQuota(subId, enabled, limitBytes, period, resetDay)
        refreshSimsNow()
    }

    suspend fun setSimUsage(subId: Int, bytes: Long) {
        sims.setUsage(subId, bytes)
        refreshSimsNow()
    }

    suspend fun resetSimUsage(subId: Int) {
        sims.resetUsage(subId)
        refreshSimsNow()
    }

    suspend fun restoreSimData(subId: Int): SimActionResult =
        sims.restoreData(subId).also { refreshSimsNow() }

    private suspend fun refreshSimsNow() {
        runCatching {
            sims.refresh(forceRead = true)
            val cards = sims.cards
            _state.update { it.copy(sims = cards) }
        }
    }

    /** 供 Web 后台读取当前完整状态的快照。 */
    fun snapshot(): GateState = _state.value

    /** Web 后台密码的最小长度。配合「连错 5 次锁 5 分钟」，8 位已经很难被猜到。 */
    private const val MIN_WEB_PASSWORD = 8
}

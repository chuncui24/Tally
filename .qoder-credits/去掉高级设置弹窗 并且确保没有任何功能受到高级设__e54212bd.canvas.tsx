import {
  BarChart,
  Callout,
  ChartComparisonGrid,
  ChartContainer,
  H1,
  LineChart,
  MetricsGrid,
  PieChart,
  ReportSection,
  ReportShell,
  Stack,
  Table,
  Text,
  type MetricItem,
} from "qoder/canvas";

// —— 报告数据契约（由 scripts/lib/breakdown.mjs 产出，plugin 注入）——
interface CatRow {
  key: string;
  label: string;
  tokens: number;
  share: number;
}
interface ToolRow {
  tool: string;
  tokens: number;
  calls: number;
  /** 平均每次调用带来的重发 token；无调用记录时 null（不给 0） */
  perCall?: number | null;
  share: number;
}
interface FileRow {
  attr: string;
  label: string;
  kind: string;
  tool: string | null;
  selfTokens: number;
  reads: number;
  trips: number;
  billed: number;
  /** 单次读取的总代价（含此后每一程重发）；reads=0 时 null */
  perRead?: number | null;
  share: number;
}
interface ReqRow {
  index: number;
  time: string | null;
  ratio: number;
  inputTokens: number;
  /** 代理或转录任一有真值即非 null；两者都没则 null（不写 0） */
  outputTokens?: number | null;
  /** proxy=代理实测 / transcript-tokens=转录 input_tokens / transcript-ratio=转录 ratio×window */
  usageSource?: "proxy" | "transcript-tokens" | "transcript-ratio" | "transcript";
  credits: number;
  originalCredits: number;
  afterCompact: boolean;
}
interface CatChild {
  tool: string | null;
  label: string;
  kind: string | null;
  tokens: number;
  share: number;
  catShare: number;
  trips: number;
}
interface CatDetail {
  key: string;
  label: string;
  tokens: number;
  share: number;
  children: CatChild[];
}
interface SubagentRow {
  agentId: string;
  agentType: string | null;
  description: string | null;
  toolUseId: string | null;
  roundTrips: number;
  billedInputTokens: number;
  peakContextRatio: number;
  credits: number;
  originalCredits: number;
  error: string | null;
}
interface SubagentTotals {
  roundTrips: number;
  billedInputTokens: number;
  credits: number;
  originalCredits: number;
}
interface Subagents {
  scanned: boolean;
  dir: string | null;
  /** 试过的候选目录；用于区分「真没子代理」与「路径没找对」。 */
  probedPaths?: string[];
  /** ok=已汇总 / no-dir=无子代理目录 / dir-empty=目录在但无 agent 文件 / no-usage=有文件但转录无 usage / error=读取抛错 */
  reason?: string;
  count: number;
  items: SubagentRow[];
  totals: SubagentTotals;
  combined: SubagentTotals;
}
/** 逐项可用性：报告里每个数字到底是模型上报的真值、按真值推导、回退默认、手工录入，还是本地根本没有。
 *  v2 旧报告没这个对象，故全部字段可选，读取时一律走默认值（旧报告只可能来自桌面端富转录）。 */
type Avail = "measured" | "derived" | "fallback" | "manual" | "unavailable";
interface Availability {
  credits?: Avail;
  roundTrips?: Avail;
  contextRatio?: Avail;
  tokens?: Avail;
  /** 输出 token：代理或转录 output_tokens 任一有真值即 measured */
  outputTokens?: Avail;
  /** 缓存命中 token：代理或转录 cache_read_input_tokens 任一有真值即 measured */
  cachedTokens?: Avail;
  categoryShare?: Avail;
  toolShare?: Avail;
  fileShare?: Avail;
  systemPrompt?: Avail;
  contextWindow?: Avail;
  compactions?: Avail;
  compactionCost?: Avail;
  model?: Avail;
  title?: Avail;
  toolCalls?: Avail;
  fileReads?: Avail;
  userTurns?: Avail;
  /** 用户压缩阈值：manual 覆盖 → manual；默认 200K → fallback */
  userContextLimit?: Avail;
}
/** 官方 UI 真值（手工录入，来自 .qoder-credits/overrides/<sessionId>.json）。
 *  IDE 端转录不含 usage，本地算不出 Credits，这是唯一的真值通道；绝不覆盖 totals，只并列展示。 */
interface ManualTruth {
  file?: string;
  credits: number | null;
  originalCredits: number | null;
  model: string | null;
  startedAt: string | null;
  endedAt: string | null;
  durationMin: number | null;
  note: string | null;
  /** 手工锁定模型窗口（如 qwen3-max=1000000），优先于 runtime-config / 反推 / fallback */
  contextWindow?: number | null;
  /** 手工指定 Qoder 压缩触发阈值（默认 200000），驱动 peakUserAdvice */
  userContextLimit?: number | null;
  /** 本地 credits ÷ 官方真值。有子代理时拿 combined 比（官方 UI 扣费 = 主链 + 子代理），
   *  否则覆盖率会被系统性低估（实测 ca2f7834：主链比 0.46、combined 比 0.89）。 */
  localCoverage?: number | null;
  /** main=只比主链 / combined=比主链+子代理 */
  localScope?: "main" | "combined";
  /** 参与对账的本地 credits（按 localScope 取 totals.credits 或 subagents.combined.credits） */
  localCredits?: number | null;
}
/** 峰值占比的「该不该压」结论。阈值算在数据层（breakdown.mjs peakAdvice），
 *  这里只管展示——否则 Canvas 与终端各持一套阈值迟早走偏。tone 直接喂 Callout。 */
interface PeakAdvice {
  level: "low" | "mid" | "sweet" | "high" | "over";
  tone: "info" | "success" | "warning" | "danger";
  text: string;
}
/** 一次压缩 = 一笔普通模型调用（整份上下文当 prompt、摘要当 completion），是会话里单笔最贵的开销。
 *  pre/post 是客户端自估口径；proxy 是能在代理日志里唯一对上时回填的供应商实测值，对不上就 null。 */
interface CompactionEvent {
  index: number;
  at: string | null;
  trigger: string | null;
  preTokens: number | null;
  postTokens: number | null;
  messagesSummarized: number | null;
  /** 压缩后首轮的往返序号与实测输入 = 压缩把上下文压到的地板 */
  nextRequestIndex: number | null;
  nextInputTokens: number | null;
  savedTokens: number | null;
  /** 数据层归一后的生效值：有代理实测就用实测，否则是客户端自估。
   *  渲染端直接取这两个，别自己按 proxy 分支——否则会与合计的口径分叉。 */
  effectiveInputTokens?: number | null;
  effectiveOutputTokens?: number | null;
  proxy?: {
    promptTokens: number;
    completionTokens: number;
    cachedTokens: number | null;
    ms: number | null;
    matchedBy: string;
  } | null;
}
interface CompactionCost {
  count: number;
  items: CompactionEvent[];
  /** measured = items 里有几笔拿到了供应商实测（其余为客户端自估） */
  totals: { preTokens: number; postTokens: number; savedTokens: number; measured?: number };
}
/** 链路健康度：代理覆盖率 + 最近记录时间 + 最近若干笔的三方归因计数。
 *  逐笔明细属于排障（CLI --request-log），报告只给一行结论。 */
interface LinkHealth {
  matched: number;
  requests: number;
  coverage: number;
  /** proxy / transcript-tokens / transcript-ratio / mixed / transcript（v3 旧报告）/ null */
  usageSource?: "proxy" | "transcript-tokens" | "transcript-ratio" | "mixed" | "transcript" | null;
  /** 三档拆分：代理实测 / 转录 input_tokens / 转录 ratio×window */
  breakdown?: { proxy: number; transcriptTokens: number; transcriptRatio: number };
  logRecords?: number;
  lastRecordAt?: string | null;
  /** 参与归因的最近笔数；0 = 运行中的代理是旧版或还没记到诊断 */
  recentRequests?: number;
  proxyErrors?: number | null;
  upstreamRejected?: number | null;
  aborted?: number | null;
  truncated?: number | null;
  noUsage?: number | null;
  slowestMs?: number | null;
  /** 被更新流量推翻的那条陈旧拉起失败记录；null = 没有 */
  supersededFailure?: { error: string; port?: number; at?: string | null } | null;
}
interface Report {
  schemaVersion: number;
  generatedAt: string;
  pluginVersion?: string;
  /** 转录来自哪一代客户端：桌面端富转录有 usage 真值，IDE 端精简转录没有。v2 旧报告无此字段。 */
  source?: "desktop-rich" | "ide-lite" | "unknown";
  /** usage 数字的来源：proxy=代理实测 / transcript-tokens=转录 input_tokens 真值 /
   *  transcript-ratio=转录 ratio×window 推导 / mixed=多档混合 / transcript=v3 旧报告兼容。无 usage 时 null。 */
  usageSource?: "proxy" | "transcript-tokens" | "transcript-ratio" | "mixed" | "transcript" | null;
  /** 可直接粘贴执行的插件入口命令（generate.mjs 用 proxy.mjs 的 selfCmd() 注入）。
   *  Windows 上是插件自带启动器的绝对路径，不要求用户装 Node；模板是静态文本，拿不到就只能硬编码。 */
  selfCmd?: string | null;
  /** 链路健康度一行结论（逐笔明细留给 CLI --request-log） */
  linkHealth?: LinkHealth | null;
  /** 代理 join 诊断（lib/proxylog.mjs）+ 配置/状态（generate.mjs 注入） */
  proxy?: {
    matched: number;
    requests: number;
    /** 三档拆分：代理实测 / 转录 input_tokens / 转录 ratio×window */
    breakdown?: { proxy: number; transcriptTokens: number; transcriptRatio: number };
    logPath?: string;
    logExists?: boolean;
    logRecords?: number;
    /** config.json 里 upstream 合法 = 用户已配置代理 */
    configured?: boolean;
    enabled?: boolean;
    port?: number;
    /** 最近一条代理记录的时间；null = 从无流量 */
    lastRecordAt?: string | null;
    /** 已配置但长期零流量（多半已改回官方模型）——软提示可 --stop-proxy */
    dormant?: boolean;
    /** 最近一次自动拉起失败（如端口被占）；ok 时为 null */
    status?: { error: string; port?: number; at?: string | null } | null;
    /** status 那条失败记录是否已被更新的流量推翻（代理在它之后还记到了流量）。
     *  status.json 只写不清，陈旧失败会把用户推去改本来正确的 Base URL，故必须判掉。 */
    statusSuperseded?: boolean;
  };
  availability?: Availability;
  manual?: ManualTruth | null;
  session: {
    id: string | null;
    title: string | null;
    /** custom-title / first-user / session-id —— 令产物文件名可解释 */
    titleSource?: string;
    model: string | null;
    /** runtime-config / manual / unavailable */
    modelSource?: string;
    cwd: string | null;
    turns: number;
    roundTrips: number;
    compactions: number;
    startedAt: string | null;
    endedAt: string | null;
  };
  context: {
    contextWindow: number;
    /** runtime-config=实测 / derived-from-usage=从 usage 反推 / manual=ManualTruth 手工锁定 /
     *  fallback=读不到静默回退 200000 / caller=调用方传入（旧枚举，兼容）。
     *  报告里每个 token 数字都要乘它，回退时必须标出来。 */
    contextWindowSource?: string;
    systemPromptTokens: number;
    netContextTokens: number;
    /** 峰值 = 当前窗口口径：自最近一次压缩起算，压缩边界处归零重新累积 */
    peakContextTokens: number;
    peakContextRatio: number;
    /** 本场历史峰值（跨压缩）；整场没压缩过时与上面相等 */
    peakSessionTokens?: number;
    peakSessionRatio?: number;
    /** 历史峰值是否值得单独交代（与当前窗口峰值相差 ≥1 个百分点），渲染端直接取用不再自判 */
    peakSessionNotable?: boolean;
    /** 峰值占比的「该不该压」结论（对模型窗口）；无有效占比时 null */
    peakAdvice?: PeakAdvice | null;
    /** 用户压缩阈值（Qoder 自动触发点），与模型窗口独立。默认 200000，ManualTruth 可覆盖 */
    userContextLimit?: number;
    /** default=内置 200K / manual=overrides 手写 / config=插件配置 / derived=实测反推 */
    userContextLimitSource?: "default" | "manual" | "config" | "derived";
    /** peakContextTokens ÷ userContextLimit */
    peakUserRatio?: number;
    /** 对用户阈值的「快自动压缩了吗」结论；与 peakAdvice 可矛盾（模型窗口未满但用户阈值已超） */
    peakUserAdvice?: PeakAdvice | null;
    /** v3.2 当前占用头条口径：段内单调递增 ⇒ 峰值≡当前，故以 netContextTokens 作头条，peak 退灰字 */
    currentContextTokens?: number;
    netUserRatio?: number;
    netUserAdvice?: PeakAdvice | null;
    netWindowRatio?: number;
    /** v3.2 自动压缩自校准：本场 trigger=auto 的实际触发点（无需外部配置）与「阈值是否被强制」判定 */
    observedAutoCompactions?: number;
    observedAutoTriggerTokens?: number | null;
    autoTriggerRatio?: number | null;
    thresholdNotEnforced?: boolean;
  };
  totals: {
    billedInputTokens: number;
    netContextTokens: number;
    peakContextTokens: number;
    amplification: number;
    attributedTokens: number;
    coverage: number;
    credits: number;
    originalCredits: number;
    /** 输出 token 总量：仅代理路径有真值，否则 0 且 availability.outputTokens=unavailable */
    outputTokens?: number;
    /** 供应商上下文缓存命中的那部分 prompt：仅代理路径有真值 */
    cachedTokens?: number;
    cachedTrips?: number;
    /** 缓存命中 ÷ 计费输入总量（全局实测约 91.5%：重复叠加的前缀正是缓存的命中对象） */
    cachedShare?: number;
    /** 两个不依赖 usage 的计数，IDE 端占比全缺时仍有可展示的真值 */
    toolCalls?: number;
    fileReads?: number;
  };
  /** credits 的分子到底覆盖了多少：与计费输入总量并排展示时，部分覆盖不说就等于把局部真值当全量。 */
  creditsCoverage?: {
    /** 真正累加进 totals.credits 的往返数 */
    trips: number;
    roundTrips: number;
    /** 这些往返的计费输入之和 */
    tokens: number;
    tokenShare: number;
    /** trips === roundTrips：全覆盖时不必再啰嗦覆盖范围 */
    full: boolean;
  };
  /** 压缩单笔成本（此前只显示「压缩 N 次」，而它是会话里单笔最贵的调用） */
  compactionCost?: CompactionCost;
  byCategory: CatRow[];
  byCategoryDetail: CatDetail[];
  byTool: ToolRow[];
  byFile: FileRow[];
  byRequest: ReqRow[];
  subagents?: Subagents;
  identity: { sumAttributed: number; billedInputTokens: number; absDiff: number; ok: boolean | null };
}

// 注入点：下一行的 REPORT 初值会被 render-canvas.mjs 按整行替换为真实报告 JSON。
const REPORT = {"schemaVersion":3.2,"generatedAt":"2026-12-12T15:09:31.716Z","source":"desktop-rich","usageSource":"transcript-ratio","availability":{"credits":"measured","roundTrips":"measured","contextRatio":"measured","tokens":"derived","outputTokens":"unavailable","cachedTokens":"unavailable","categoryShare":"derived","toolShare":"derived","fileShare":"derived","systemPrompt":"derived","contextWindow":"fallback","compactions":"measured","compactionCost":"measured","model":"measured","title":"measured","toolCalls":"measured","fileReads":"measured","userTurns":"measured","userContextLimit":"fallback"},"session":{"id":"e54212bd-ee25-4392-b1ce-b2ac64200e4c","title":"去掉高级设置弹窗 并且确保没有任何功能受到高级设","titleSource":"first-user","model":"mmodel_latest","modelSource":"runtime-config","cwd":"D:\\Tally","turns":5,"roundTrips":197,"compactions":0,"startedAt":"2026-12-12T14:04:11.801Z","endedAt":"2026-12-12T15:09:31.489Z"},"context":{"contextWindow":200000,"contextWindowSource":"fallback","systemPromptTokens":27393,"netContextTokens":53451,"peakContextTokens":145489,"peakContextRatio":0.727445,"peakSessionTokens":145489,"peakSessionRatio":0.727445,"peakSessionNotable":false,"peakAdvice":{"level":"sweet","tone":"success","text":"正处性价比区间（65–85%）。此时压一次每轮省得最多，且第一轮就回本"},"userContextLimit":200000,"userContextLimitSource":"default","peakUserRatio":0.727445,"peakUserAdvice":{"level":"sweet","tone":"success","text":"正处性价比区间（65–85%）。此时压一次每轮省得最多，且第一轮就回本"},"currentContextTokens":53451,"netUserRatio":0.267255,"netUserAdvice":{"level":"low","tone":"info","text":"低于盈亏线（39%）。此时压缩在 token 上是亏的：省下的还不够付摘要输出加压缩后重读，别压"},"netWindowRatio":0.267255,"observedAutoCompactions":0,"observedAutoTriggerTokens":null,"autoTriggerRatio":null,"thresholdNotEnforced":false},"totals":{"billedInputTokens":10080334,"netContextTokens":53451,"peakContextTokens":145489,"amplification":188.59,"attributedTokens":10080334,"coverage":1,"credits":378.942,"originalCredits":431.931,"outputTokens":0,"cachedTokens":0,"cachedTrips":0,"cachedShare":0,"toolCalls":217,"fileReads":89},"creditsCoverage":{"trips":197,"roundTrips":197,"tokens":10080334,"tokenShare":1.0000000000000002,"full":true},"compactionCost":{"count":0,"items":[],"totals":{"preTokens":0,"postTokens":0,"savedTokens":0,"measured":0}},"proxy":{"matched":0,"requests":197,"breakdown":{"proxy":0,"transcriptTokens":0,"transcriptRatio":197},"logPath":"C:\\Users\\Administrator\\.qoder-credits-proxy\\usage.jsonl","logExists":false,"logRecords":0,"configured":false,"enabled":true,"port":49787,"lastRecordAt":null,"dormant":false,"status":null,"statusSuperseded":false},"byCategory":[{"key":"tool_result","label":"工具返回","tokens":2286985,"share":0.22687593920142962},{"key":"system","label":"系统提示词","tokens":5396421,"share":0.5353414876927689},{"key":"assistant_thinking","label":"模型思考","tokens":787514,"share":0.07812378313374126},{"key":"assistant_tool_use","label":"工具调用","tokens":346900,"share":0.03441352045969228},{"key":"assistant_text","label":"模型回复","tokens":39289,"share":0.003897544425254543},{"key":"user_input","label":"用户输入","tokens":249397,"share":0.024740967964955674},{"key":"attachment","label":"附件/技能","tokens":973828,"share":0.09660675712215919}],"byCategoryDetail":[{"key":"tool_result","label":"工具返回","tokens":2286985,"share":0.22687593920142962,"children":[{"tool":"Bash","label":"（无路径）","kind":"shell","tokens":783273,"share":0.07770305942158687,"catShare":0.34249140607457257,"trips":12423},{"tool":"WebFetch","label":"（无路径）","kind":"other","tokens":349870,"share":0.03470819383060182,"catShare":0.15298314115092868,"trips":421},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixThemeSettingsScreen.kt","kind":"read","tokens":218437,"share":0.02166965456211283,"catShare":0.09551323352483682,"trips":192},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsScreen.kt","kind":"read","tokens":187863,"share":0.01863660772231824,"catShare":0.0821444873701301,"trips":1122},{"tool":"WebSearch","label":"小米 超级岛 焦点通知 miui.focus.notif API 开发 接入 HyperOS","kind":"other","tokens":117309,"share":0.011637398193386259,"catShare":0.05129410476204842,"trips":168},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsSubPages.kt","kind":"read","tokens":102952,"share":0.01021319407557563,"catShare":0.04501664703416585,"trips":431},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/ui/ThemeSettingsActivity.java","kind":"read","tokens":102534,"share":0.010171666923365434,"catShare":0.04483360800254194,"trips":191},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixNavStack.kt","kind":"read","tokens":73079,"share":0.00724962417510959,"catShare":0.03195413405505764,"trips":175},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixFloatingNavBar.kt","kind":"read","tokens":63660,"share":0.006315306822450374,"catShare":0.027835947895926458,"trips":330},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/ui/AutoTrackConfirmActivity.java","kind":"read","tokens":58001,"share":0.005753900754270076,"catShare":0.02536144103479184,"trips":344},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/util/AutoTrackLogManager.java","kind":"read","tokens":47005,"share":0.004663086196774978,"catShare":0.020553462888961975,"trips":295},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/util/ThemeConfig.kt","kind":"read","tokens":33917,"share":0.0033646945228574783,"catShare":0.014830548072663478,"trips":288},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/ui/SettingsActivity.java","kind":"read","tokens":24182,"share":0.002398881118118165,"catShare":0.010573536914323653,"trips":622},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixRecordEditorActivity.kt","kind":"read","tokens":18761,"share":0.0018611496915226882,"catShare":0.008203380658494087,"trips":174},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixGlassBackdropView.kt","kind":"read","tokens":15642,"share":0.001551701611618245,"catShare":0.006839427825974007,"trips":160},{"tool":null,"label":"其他 32 项","kind":null,"tokens":90499,"share":0.008977819579758997,"catShare":0.039571492734573874,"trips":5601}]},{"key":"system","label":"系统提示词","tokens":5396421,"share":0.5353414876927689,"children":[]},{"key":"assistant_thinking","label":"模型思考","tokens":787514,"share":0.07812378313374126,"children":[]},{"key":"assistant_tool_use","label":"工具调用","tokens":346900,"share":0.03441352045969228,"children":[{"tool":"Bash","label":"（无路径）","kind":"shell","tokens":164066,"share":0.01627584546910623,"catShare":0.4729491563692163,"trips":12423},{"tool":"Agent","label":"（无路径）","kind":"other","tokens":18942,"share":0.0018790969149890212,"catShare":0.054603449164405064,"trips":168},{"tool":"Write","label":"app/src/main/java/com/example/budgetapp/util/SuperIslandNotifier.java","kind":"write","tokens":18156,"share":0.0018011254004488162,"catShare":0.05233772588185014,"trips":66},{"tool":"AskUserQuestion","label":"（无路径）","kind":"other","tokens":16949,"share":0.0016814194687123178,"catShare":0.04885926944561582,"trips":165},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsScreen.kt","kind":"write","tokens":11769,"share":0.0011675421201725387,"catShare":0.0339268434201625,"trips":774},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/ui/SettingsActivity.java","kind":"write","tokens":11545,"share":0.001145345235074429,"catShare":0.03328183864292361,"trips":453},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsSubPages.kt","kind":"write","tokens":11471,"share":0.0011380034064329392,"catShare":0.03306849724270015,"trips":323},{"tool":"Write","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixThemeSettingsScreen.kt","kind":"write","tokens":10986,"share":0.001089823333034223,"catShare":0.03166846397800849,"trips":103},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/ui/AutoTrackConfirmActivity.java","kind":"write","tokens":10872,"share":0.0010785816648670988,"catShare":0.03134179968975901,"trips":91},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixAboutSubPages.kt","kind":"write","tokens":8945,"share":0.0008874201345644619,"catShare":0.02578696171476776,"trips":259},{"tool":"WebFetch","label":"（无路径）","kind":"other","tokens":7140,"share":0.0007083526015929113,"catShare":0.020583555304159815,"trips":421},{"tool":"Skill","label":"（无路径）","kind":"other","tokens":6695,"share":0.0006641983147151526,"catShare":0.019300504738918294,"trips":196},{"tool":"Read","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsScreen.kt","kind":"read","tokens":4215,"share":0.00041817364234947096,"catShare":0.012151434574654098,"trips":1122},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/util/ThemeConfig.kt","kind":"write","tokens":4108,"share":0.00040754377060708965,"catShare":0.011842548078870214,"trips":105},{"tool":"Edit","label":"app/src/main/java/com/example/budgetapp/ui/UserNoticeActivity.java","kind":"write","tokens":3999,"share":0.00039670459383973276,"catShare":0.011527579525157363,"trips":229},{"tool":null,"label":"其他 32 项","kind":null,"tokens":37039,"share":0.0036743443891860423,"catShare":0.106770372228837,"trips":6039}]},{"key":"assistant_text","label":"模型回复","tokens":39289,"share":0.003897544425254543,"children":[]},{"key":"user_input","label":"用户输入","tokens":249397,"share":0.024740967964955674,"children":[]},{"key":"attachment","label":"附件/技能","tokens":973828,"share":0.09660675712215919,"children":[]}],"byTool":[{"tool":"Read","tokens":1031274,"calls":44,"perCall":23438,"share":0.10230558620252625},{"tool":"Bash","tokens":947339,"calls":122,"perCall":7765,"share":0.09397890489069338},{"tool":"WebFetch","tokens":357011,"calls":3,"perCall":119004,"share":0.03541654643219471},{"tool":"WebSearch","tokens":117901,"calls":1,"perCall":117901,"share":0.011696119971979675},{"tool":"Edit","tokens":88740,"calls":41,"perCall":2164,"share":0.00880324368142608},{"tool":"Write","tokens":29857,"calls":2,"perCall":14928,"share":0.0029618758680842894},{"tool":"Agent","tokens":23403,"calls":1,"perCall":23403,"share":0.0023216074608179084},{"tool":"AskUserQuestion","tokens":21387,"calls":1,"perCall":21387,"share":0.002121619415456745},{"tool":"Grep","tokens":9726,"calls":1,"perCall":9726,"share":0.0009648237280250449},{"tool":"Skill","tokens":7249,"calls":1,"perCall":7249,"share":0.0007191320099171576}],"byFile":[{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixThemeSettingsScreen.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixThemeSettingsScreen.kt","kind":"read","tool":"Read","selfTokens":6282,"reads":3,"trips":794,"billed":233842,"perRead":77947,"share":0.023197874245312725},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixSettingsScreen.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsScreen.kt","kind":"read","tool":"Read","selfTokens":10432,"reads":16,"trips":3792,"billed":205783,"perRead":12861,"share":0.020414288737987545},{"attr":"file:小米 超级岛 焦点通知 miui.focus.notif API 开发 接入 HyperOS","label":"小米 超级岛 焦点通知 miui.focus.notif API 开发 接入 HyperOS","kind":"other","tool":"WebSearch","selfTokens":5577,"reads":1,"trips":336,"billed":117901,"perRead":117901,"share":0.011696119971979675},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixSettingsSubPages.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsSubPages.kt","kind":"read","tool":"Read","selfTokens":8696,"reads":11,"trips":1508,"billed":117152,"perRead":10650,"share":0.011621844789569563},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\ui\\ThemeSettingsActivity.java","label":"app/src/main/java/com/example/budgetapp/ui/ThemeSettingsActivity.java","kind":"read","tool":"Read","selfTokens":2279,"reads":1,"trips":382,"billed":103717,"perRead":103717,"share":0.010289049675255141},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixNavStack.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixNavStack.kt","kind":"read","tool":"Read","selfTokens":2613,"reads":1,"trips":350,"billed":73956,"perRead":73956,"share":0.007336664589295639},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\ui\\AutoTrackConfirmActivity.java","label":"app/src/main/java/com/example/budgetapp/ui/AutoTrackConfirmActivity.java","kind":"read","tool":"Read","selfTokens":3708,"reads":3,"trips":870,"billed":70803,"perRead":23601,"share":0.007023889757864207},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixFloatingNavBar.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixFloatingNavBar.kt","kind":"read","tool":"Read","selfTokens":3899,"reads":3,"trips":710,"billed":65523,"perRead":21841,"share":0.006500053274183576},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\util\\AutoTrackLogManager.java","label":"app/src/main/java/com/example/budgetapp/util/AutoTrackLogManager.java","kind":"read","tool":"Read","selfTokens":2200,"reads":3,"trips":812,"billed":50826,"perRead":16942,"share":0.005042109833350248},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\util\\ThemeConfig.kt","label":"app/src/main/java/com/example/budgetapp/util/ThemeConfig.kt","kind":"read","tool":"Read","selfTokens":2946,"reads":3,"trips":786,"billed":39475,"perRead":13158,"share":0.0039160519902340235},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\ui\\SettingsActivity.java","label":"app/src/main/java/com/example/budgetapp/ui/SettingsActivity.java","kind":"read","tool":"Read","selfTokens":3378,"reads":7,"trips":2150,"billed":38142,"perRead":5449,"share":0.0037838444874784354},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\util\\SuperIslandNotifier.java","label":"app/src/main/java/com/example/budgetapp/util/SuperIslandNotifier.java","kind":"write","tool":"Write","selfTokens":3323,"reads":2,"trips":262,"billed":20885,"perRead":10443,"share":0.0020718845703341813},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixRecordEditorActivity.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixRecordEditorActivity.kt","kind":"read","tool":"Read","selfTokens":721,"reads":1,"trips":348,"billed":19661,"perRead":19661,"share":0.001950419952889328},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\viewmodel\\FinanceViewModel.java","label":"app/src/main/java/com/example/budgetapp/viewmodel/FinanceViewModel.java","kind":"read","tool":"Read","selfTokens":2789,"reads":5,"trips":644,"billed":18348,"perRead":3670,"share":0.0018202094803572316},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixAboutSubPages.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixAboutSubPages.kt","kind":"read","tool":"Read","selfTokens":1730,"reads":4,"trips":1046,"billed":18306,"perRead":4576,"share":0.0018159813157926645},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\ui\\UserNoticeActivity.java","label":"app/src/main/java/com/example/budgetapp/ui/UserNoticeActivity.java","kind":"read","tool":"Read","selfTokens":1760,"reads":4,"trips":956,"billed":17611,"perRead":4403,"share":0.0017470718021006615},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixGlassBackdropView.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixGlassBackdropView.kt","kind":"read","tool":"Read","selfTokens":1205,"reads":1,"trips":320,"billed":16041,"perRead":16041,"share":0.0015913195251063704},{"attr":"file:D:\\Tally","label":"D:/Tally","kind":"search","tool":"Grep","selfTokens":197,"reads":1,"trips":390,"billed":9726,"perRead":9726,"share":0.0009648237280250449},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixWallpaperMirrorView.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixWallpaperMirrorView.kt","kind":"read","tool":"Read","selfTokens":569,"reads":1,"trips":320,"billed":7575,"perRead":7575,"share":0.000751419759158112},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixSettingsSubPagesPart2.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsSubPagesPart2.kt","kind":"read","tool":"Read","selfTokens":745,"reads":2,"trips":436,"billed":7095,"perRead":3548,"share":0.0007038480842372084},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\miuix\\MiuixWallpaperGlass.kt","label":"app/src/main/java/com/example/budgetapp/miuix/MiuixWallpaperGlass.kt","kind":"read","tool":"Read","selfTokens":1952,"reads":7,"trips":424,"billed":6141,"perRead":877,"share":0.0006092055176456704},{"attr":"file:C:\\Users\\Administrator\\AppData\\Local\\Temp\\tallyvid\\sheet1.png","label":"C:/Users/Administrator/AppData/Local/Temp/tallyvid/sheet1.png","kind":"read","tool":"Read","selfTokens":121,"reads":1,"trips":380,"billed":5392,"perRead":5392,"share":0.0005349300424414852},{"attr":"file:C:\\Users\\Administrator\\AppData\\Local\\Temp\\tallyvid\\sheet_a.png","label":"C:/Users/Administrator/AppData/Local/Temp/tallyvid/sheet_a.png","kind":"read","tool":"Read","selfTokens":120,"reads":1,"trips":376,"billed":5099,"perRead":5099,"share":0.000505815258682203},{"attr":"file:C:\\Users\\Administrator\\AppData\\Local\\Temp\\tallyvid\\pair.png","label":"C:/Users/Administrator/AppData/Local/Temp/tallyvid/pair.png","kind":"read","tool":"Read","selfTokens":121,"reads":1,"trips":372,"billed":4871,"perRead":4871,"share":0.00048322173934932887},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\ui\\DetailsFragment.java","label":"app/src/main/java/com/example/budgetapp/ui/DetailsFragment.java","kind":"write","tool":"Edit","selfTokens":726,"reads":4,"trips":140,"billed":1303,"perRead":326,"share":0.0001292142720984238},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\example\\budgetapp\\service\\QuickAddTileService.java","label":"app/src/main/java/com/example/budgetapp/service/QuickAddTileService.java","kind":"write","tool":"Edit","selfTokens":215,"reads":1,"trips":116,"billed":1203,"perRead":1203,"share":0.0001193052324931112},{"attr":"file:D:\\Tally\\app\\src\\main\\java\\com\\google\\android\\accessibility\\selecttospeak\\SelectToSpeakService.java","label":"app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java","kind":"write","tool":"Edit","selfTokens":214,"reads":1,"trips":108,"billed":1121,"perRead":1121,"share":0.0001111878188188095}],"byAttr":[{"attr":"system","tokens":5396421,"share":0.5353414876927689},{"attr":"tool_result|Read","tokens":1008626,"share":0.10005875086827726},{"attr":"attachment","tokens":973828,"share":0.09660675712215919},{"attr":"assistant_thinking","tokens":787514,"share":0.07812378313374126},{"attr":"tool_result|Bash","tokens":783273,"share":0.07770305942158687},{"attr":"tool_result|WebFetch","tokens":349870,"share":0.03470819383060182},{"attr":"user_input","tokens":249397,"share":0.024740967964955674},{"attr":"tool_use|Bash","tokens":164066,"share":0.01627584546910623},{"attr":"tool_result|WebSearch","tokens":117309,"share":0.011637398193386259},{"attr":"tool_use|Edit","tokens":79391,"share":0.0078758671201066},{"attr":"assistant_text","tokens":39289,"share":0.003897544425254543},{"attr":"tool_use|Write","tokens":29142,"share":0.0028909487334830395},{"attr":"tool_use|Read","tokens":22649,"share":0.0022468353342482076},{"attr":"tool_use|Agent","tokens":18942,"share":0.0018790969149890212},{"attr":"tool_use|AskUserQuestion","tokens":16949,"share":0.0016814194687123178},{"attr":"tool_result|Edit","tokens":9348,"share":0.0009273765613195072},{"attr":"tool_result|Grep","tokens":8393,"share":0.0008325890038794809},{"attr":"tool_use|WebFetch","tokens":7140,"share":0.0007083526015929113},{"attr":"tool_use|Skill","tokens":6695,"share":0.0006641983147151526},{"attr":"tool_result|Agent","tokens":4461,"share":0.000442510545828888},{"attr":"tool_result|AskUserQuestion","tokens":4437,"share":0.0004401999467444267},{"attr":"tool_use|Grep","tokens":1333,"share":0.00013223472414556457},{"attr":"tool_result|Write","tokens":715,"share":0.00007092713460125117},{"attr":"tool_use|WebSearch","tokens":592,"share":0.00005872177859340691},{"attr":"tool_result|Skill","tokens":554,"share":0.00005493369520200508}],"byRequest":[{"index":1,"time":"22:04","ratio":0.22313,"inputTokens":44626,"outputTokens":null,"usageSource":"transcript-ratio","credits":4.506,"originalCredits":4.506,"afterCompact":false},{"index":2,"time":"22:04","ratio":0.243355,"inputTokens":48671,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.368,"originalCredits":1.368,"afterCompact":false},{"index":3,"time":"22:05","ratio":0.24853,"inputTokens":49706,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.688,"originalCredits":0.688,"afterCompact":false},{"index":4,"time":"22:05","ratio":0.25676,"inputTokens":51352,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.027,"originalCredits":1.027,"afterCompact":false},{"index":5,"time":"22:05","ratio":0.26059,"inputTokens":52118,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.709,"originalCredits":0.709,"afterCompact":false},{"index":6,"time":"22:06","ratio":0.28289,"inputTokens":56578,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.394,"originalCredits":1.394,"afterCompact":false},{"index":7,"time":"22:06","ratio":0.29505,"inputTokens":59010,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.903,"originalCredits":0.903,"afterCompact":false},{"index":8,"time":"22:06","ratio":0.310915,"inputTokens":62183,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.441,"originalCredits":1.441,"afterCompact":false},{"index":9,"time":"22:06","ratio":0.314205,"inputTokens":62841,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.634,"originalCredits":0.634,"afterCompact":false},{"index":10,"time":"22:07","ratio":0.32859,"inputTokens":65718,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.874,"originalCredits":1.874,"afterCompact":false},{"index":11,"time":"22:07","ratio":0.335225,"inputTokens":67045,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.669,"originalCredits":0.669,"afterCompact":false},{"index":12,"time":"22:07","ratio":0.342765,"inputTokens":68553,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.531,"originalCredits":1.531,"afterCompact":false},{"index":13,"time":"22:08","ratio":0.348735,"inputTokens":69747,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.866,"originalCredits":0.866,"afterCompact":false},{"index":14,"time":"22:08","ratio":0.35909,"inputTokens":71818,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.081,"originalCredits":1.081,"afterCompact":false},{"index":15,"time":"22:08","ratio":0.3712,"inputTokens":74240,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.217,"originalCredits":1.217,"afterCompact":false},{"index":16,"time":"22:09","ratio":0.378585,"inputTokens":75717,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.98,"originalCredits":0.98,"afterCompact":false},{"index":17,"time":"22:09","ratio":0.38883,"inputTokens":77766,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.771,"originalCredits":1.771,"afterCompact":false},{"index":18,"time":"22:09","ratio":0.406675,"inputTokens":81335,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.535,"originalCredits":1.535,"afterCompact":false},{"index":19,"time":"22:10","ratio":0.41639,"inputTokens":83278,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.17,"originalCredits":1.17,"afterCompact":false},{"index":20,"time":"22:10","ratio":0.425925,"inputTokens":85185,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.361,"originalCredits":1.361,"afterCompact":false},{"index":21,"time":"22:10","ratio":0.43009,"inputTokens":86018,"outputTokens":null,"usageSource":"transcript-ratio","credits":0.994,"originalCredits":0.994,"afterCompact":false},{"index":22,"time":"22:11","ratio":0.432915,"inputTokens":86583,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.41,"originalCredits":1.41,"afterCompact":false},{"index":23,"time":"22:11","ratio":0.447825,"inputTokens":89565,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.537,"originalCredits":1.537,"afterCompact":false},{"index":24,"time":"22:11","ratio":0.454465,"inputTokens":90893,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.281,"originalCredits":1.281,"afterCompact":false},{"index":25,"time":"22:12","ratio":0.461495,"inputTokens":92299,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.215,"originalCredits":1.215,"afterCompact":false},{"index":26,"time":"22:12","ratio":0.47361,"inputTokens":94722,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.537,"originalCredits":1.537,"afterCompact":false},{"index":27,"time":"22:12","ratio":0.482055,"inputTokens":96411,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.142,"originalCredits":1.142,"afterCompact":false},{"index":28,"time":"22:12","ratio":0.49067,"inputTokens":98134,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.304,"originalCredits":1.304,"afterCompact":false},{"index":29,"time":"22:13","ratio":0.502905,"inputTokens":100581,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.002,"originalCredits":2.002,"afterCompact":false},{"index":30,"time":"22:13","ratio":0.52885,"inputTokens":105770,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.057,"originalCredits":2.057,"afterCompact":false},{"index":31,"time":"22:14","ratio":0.61901,"inputTokens":123802,"outputTokens":null,"usageSource":"transcript-ratio","credits":4.999,"originalCredits":4.999,"afterCompact":false},{"index":32,"time":"22:15","ratio":0.63446,"inputTokens":126892,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.815,"originalCredits":2.815,"afterCompact":false},{"index":33,"time":"22:17","ratio":0.646415,"inputTokens":129283,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.909,"originalCredits":1.909,"afterCompact":false},{"index":34,"time":"22:18","ratio":0.66317,"inputTokens":132634,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.221,"originalCredits":2.221,"afterCompact":false},{"index":35,"time":"22:18","ratio":0.671655,"inputTokens":134331,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.38,"originalCredits":2.38,"afterCompact":false},{"index":36,"time":"22:19","ratio":0.68039,"inputTokens":136078,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.848,"originalCredits":1.848,"afterCompact":false},{"index":37,"time":"22:22","ratio":0.694295,"inputTokens":138859,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.883,"originalCredits":1.883,"afterCompact":false},{"index":38,"time":"22:23","ratio":0.70479,"inputTokens":140958,"outputTokens":null,"usageSource":"transcript-ratio","credits":3.463,"originalCredits":3.463,"afterCompact":false},{"index":39,"time":"22:23","ratio":0.727445,"inputTokens":145489,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.369,"originalCredits":2.369,"afterCompact":false},{"index":40,"time":"22:27","ratio":0.146679,"inputTokens":29336,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.786,"originalCredits":1.786,"afterCompact":false},{"index":41,"time":"22:27","ratio":0.148215,"inputTokens":29643,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.689,"originalCredits":1.689,"afterCompact":false},{"index":42,"time":"22:27","ratio":0.149358,"inputTokens":29872,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.769,"originalCredits":1.769,"afterCompact":false},{"index":43,"time":"22:27","ratio":0.15016,"inputTokens":30032,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.698,"originalCredits":1.698,"afterCompact":false},{"index":44,"time":"22:27","ratio":0.150641,"inputTokens":30128,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.69,"originalCredits":1.69,"afterCompact":false},{"index":45,"time":"22:27","ratio":0.151539,"inputTokens":30308,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.613,"originalCredits":1.613,"afterCompact":false},{"index":46,"time":"22:27","ratio":0.151728,"inputTokens":30346,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.668,"originalCredits":1.668,"afterCompact":false},{"index":47,"time":"22:28","ratio":0.152116,"inputTokens":30423,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.793,"originalCredits":1.793,"afterCompact":false},{"index":48,"time":"22:28","ratio":0.152696,"inputTokens":30539,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.592,"originalCredits":1.592,"afterCompact":false},{"index":49,"time":"22:28","ratio":0.153727,"inputTokens":30745,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.727,"originalCredits":1.727,"afterCompact":false},{"index":50,"time":"22:28","ratio":0.154365,"inputTokens":30873,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.998,"originalCredits":1.998,"afterCompact":false},{"index":51,"time":"22:28","ratio":0.15515,"inputTokens":31030,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.581,"originalCredits":1.581,"afterCompact":false},{"index":52,"time":"22:29","ratio":0.155352,"inputTokens":31070,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.533,"originalCredits":1.533,"afterCompact":false},{"index":53,"time":"22:29","ratio":0.155772,"inputTokens":31154,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.679,"originalCredits":1.679,"afterCompact":false},{"index":54,"time":"22:29","ratio":0.156051,"inputTokens":31210,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.584,"originalCredits":1.584,"afterCompact":false},{"index":55,"time":"22:29","ratio":0.156244,"inputTokens":31249,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.593,"originalCredits":1.593,"afterCompact":false},{"index":56,"time":"22:29","ratio":0.156715,"inputTokens":31343,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.756,"originalCredits":1.756,"afterCompact":false},{"index":57,"time":"22:30","ratio":0.157299,"inputTokens":31460,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.924,"originalCredits":1.924,"afterCompact":false},{"index":58,"time":"22:30","ratio":0.158029,"inputTokens":31606,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.718,"originalCredits":1.718,"afterCompact":false},{"index":59,"time":"22:30","ratio":0.15902,"inputTokens":31804,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.863,"originalCredits":1.863,"afterCompact":false},{"index":60,"time":"22:30","ratio":0.159467,"inputTokens":31893,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.838,"originalCredits":1.838,"afterCompact":false},{"index":61,"time":"22:31","ratio":0.163237,"inputTokens":32647,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.684,"originalCredits":2.684,"afterCompact":false},{"index":62,"time":"22:31","ratio":0.164489,"inputTokens":32898,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.897,"originalCredits":1.897,"afterCompact":false},{"index":63,"time":"22:31","ratio":0.165241,"inputTokens":33048,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.39,"originalCredits":2.39,"afterCompact":false},{"index":64,"time":"22:32","ratio":0.166579,"inputTokens":33316,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.886,"originalCredits":1.886,"afterCompact":false},{"index":65,"time":"22:32","ratio":0.1676,"inputTokens":33520,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.807,"originalCredits":1.807,"afterCompact":false},{"index":66,"time":"22:32","ratio":0.168457,"inputTokens":33691,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.773,"originalCredits":1.773,"afterCompact":false},{"index":67,"time":"22:32","ratio":0.16897,"inputTokens":33794,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.035,"originalCredits":2.035,"afterCompact":false},{"index":68,"time":"22:33","ratio":0.169599,"inputTokens":33920,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.807,"originalCredits":1.807,"afterCompact":false},{"index":69,"time":"22:33","ratio":0.169942,"inputTokens":33988,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.078,"originalCredits":2.078,"afterCompact":false},{"index":70,"time":"22:33","ratio":0.170697,"inputTokens":34139,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.793,"originalCredits":1.793,"afterCompact":false},{"index":71,"time":"22:33","ratio":0.171009,"inputTokens":34202,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.907,"originalCredits":1.907,"afterCompact":false},{"index":72,"time":"22:33","ratio":0.17196,"inputTokens":34392,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.837,"originalCredits":1.837,"afterCompact":false},{"index":73,"time":"22:34","ratio":0.172197,"inputTokens":34439,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.761,"originalCredits":1.761,"afterCompact":false},{"index":74,"time":"22:34","ratio":0.17245,"inputTokens":34490,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.72,"originalCredits":1.72,"afterCompact":false},{"index":75,"time":"22:34","ratio":0.172769,"inputTokens":34554,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.54,"originalCredits":2.54,"afterCompact":false},{"index":76,"time":"22:34","ratio":0.174226,"inputTokens":34845,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.141,"originalCredits":2.141,"afterCompact":false},{"index":77,"time":"22:35","ratio":0.174996,"inputTokens":34999,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.047,"originalCredits":2.047,"afterCompact":false},{"index":78,"time":"22:35","ratio":0.175651,"inputTokens":35130,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.986,"originalCredits":1.986,"afterCompact":false},{"index":79,"time":"22:35","ratio":0.176339,"inputTokens":35268,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.101,"originalCredits":2.101,"afterCompact":false},{"index":80,"time":"22:35","ratio":0.177022,"inputTokens":35404,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.298,"originalCredits":2.298,"afterCompact":false},{"index":81,"time":"22:35","ratio":0.178191,"inputTokens":35638,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.804,"originalCredits":1.804,"afterCompact":false},{"index":82,"time":"22:36","ratio":0.179093,"inputTokens":35819,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.979,"originalCredits":1.979,"afterCompact":false},{"index":83,"time":"22:36","ratio":0.179402,"inputTokens":35880,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.818,"originalCredits":1.818,"afterCompact":false},{"index":84,"time":"22:36","ratio":0.179623,"inputTokens":35925,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.884,"originalCredits":1.884,"afterCompact":false},{"index":85,"time":"22:36","ratio":0.180159,"inputTokens":36032,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.888,"originalCredits":1.888,"afterCompact":false},{"index":86,"time":"22:36","ratio":0.181076,"inputTokens":36215,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.966,"originalCredits":1.966,"afterCompact":false},{"index":87,"time":"22:37","ratio":0.181339,"inputTokens":36268,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.833,"originalCredits":1.833,"afterCompact":false},{"index":88,"time":"22:37","ratio":0.181909,"inputTokens":36382,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.919,"originalCredits":1.919,"afterCompact":false},{"index":89,"time":"22:37","ratio":0.18226,"inputTokens":36452,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.834,"originalCredits":1.834,"afterCompact":false},{"index":90,"time":"22:37","ratio":0.182434,"inputTokens":36487,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.87,"originalCredits":1.87,"afterCompact":false},{"index":91,"time":"22:38","ratio":0.184675,"inputTokens":36935,"outputTokens":null,"usageSource":"transcript-ratio","credits":4.283,"originalCredits":4.283,"afterCompact":false},{"index":92,"time":"22:38","ratio":0.188719,"inputTokens":37744,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.235,"originalCredits":2.235,"afterCompact":false},{"index":93,"time":"22:41","ratio":0.19075,"inputTokens":38150,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.723,"originalCredits":2.154,"afterCompact":false},{"index":94,"time":"22:41","ratio":0.191155,"inputTokens":38231,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.946,"originalCredits":2.433,"afterCompact":false},{"index":95,"time":"22:42","ratio":0.192135,"inputTokens":38427,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.801,"originalCredits":2.251,"afterCompact":false},{"index":96,"time":"22:42","ratio":0.192852,"inputTokens":38570,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.575,"originalCredits":1.969,"afterCompact":false},{"index":97,"time":"22:42","ratio":0.193096,"inputTokens":38619,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.603,"originalCredits":2.003,"afterCompact":false},{"index":98,"time":"22:42","ratio":0.193419,"inputTokens":38684,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.546,"originalCredits":1.933,"afterCompact":false},{"index":99,"time":"22:43","ratio":0.193608,"inputTokens":38722,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.415,"originalCredits":3.019,"afterCompact":false},{"index":100,"time":"22:43","ratio":0.196482,"inputTokens":39296,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.011,"originalCredits":2.514,"afterCompact":false},{"index":101,"time":"22:43","ratio":0.197436,"inputTokens":39487,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.858,"originalCredits":2.322,"afterCompact":false},{"index":102,"time":"22:44","ratio":0.198141,"inputTokens":39628,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.581,"originalCredits":1.976,"afterCompact":false},{"index":103,"time":"22:44","ratio":0.198322,"inputTokens":39664,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.612,"originalCredits":2.015,"afterCompact":false},{"index":104,"time":"22:44","ratio":0.199235,"inputTokens":39847,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.73,"originalCredits":2.163,"afterCompact":false},{"index":105,"time":"22:44","ratio":0.199837,"inputTokens":39967,"outputTokens":null,"usageSource":"transcript-ratio","credits":3.007,"originalCredits":3.758,"afterCompact":false},{"index":106,"time":"22:45","ratio":0.202935,"inputTokens":40587,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.15,"originalCredits":2.688,"afterCompact":false},{"index":107,"time":"22:45","ratio":0.204114,"inputTokens":40823,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.655,"originalCredits":2.068,"afterCompact":false},{"index":108,"time":"22:45","ratio":0.205087,"inputTokens":41017,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.563,"originalCredits":3.203,"afterCompact":false},{"index":109,"time":"22:46","ratio":0.207269,"inputTokens":41454,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.842,"originalCredits":2.302,"afterCompact":false},{"index":110,"time":"22:46","ratio":0.207851,"inputTokens":41570,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.87,"originalCredits":2.338,"afterCompact":false},{"index":111,"time":"22:47","ratio":0.208908,"inputTokens":41782,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.968,"originalCredits":2.46,"afterCompact":false},{"index":112,"time":"22:47","ratio":0.210198,"inputTokens":42040,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.847,"originalCredits":2.309,"afterCompact":false},{"index":113,"time":"22:47","ratio":0.210901,"inputTokens":42180,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.7,"originalCredits":2.125,"afterCompact":false},{"index":114,"time":"22:47","ratio":0.211015,"inputTokens":42203,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.732,"originalCredits":2.165,"afterCompact":false},{"index":115,"time":"22:48","ratio":0.212183,"inputTokens":42437,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.023,"originalCredits":2.529,"afterCompact":false},{"index":116,"time":"22:48","ratio":0.212822,"inputTokens":42564,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.853,"originalCredits":2.316,"afterCompact":false},{"index":117,"time":"22:48","ratio":0.213327,"inputTokens":42665,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.717,"originalCredits":2.147,"afterCompact":false},{"index":118,"time":"22:48","ratio":0.213818,"inputTokens":42764,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.795,"originalCredits":2.244,"afterCompact":false},{"index":119,"time":"22:48","ratio":0.214688,"inputTokens":42938,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.97,"originalCredits":2.463,"afterCompact":false},{"index":120,"time":"22:49","ratio":0.215274,"inputTokens":43055,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.718,"originalCredits":2.147,"afterCompact":false},{"index":121,"time":"22:49","ratio":0.215484,"inputTokens":43097,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.75,"originalCredits":2.187,"afterCompact":false},{"index":122,"time":"22:49","ratio":0.215709,"inputTokens":43142,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.679,"originalCredits":2.099,"afterCompact":false},{"index":123,"time":"22:49","ratio":0.216821,"inputTokens":43364,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.848,"originalCredits":2.31,"afterCompact":false},{"index":124,"time":"22:50","ratio":0.217881,"inputTokens":43576,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.388,"originalCredits":2.985,"afterCompact":false},{"index":125,"time":"22:50","ratio":0.219473,"inputTokens":43895,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.753,"originalCredits":2.191,"afterCompact":false},{"index":126,"time":"22:50","ratio":0.220956,"inputTokens":44191,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.128,"originalCredits":2.66,"afterCompact":false},{"index":127,"time":"22:50","ratio":0.221704,"inputTokens":44341,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.845,"originalCredits":2.307,"afterCompact":false},{"index":128,"time":"22:51","ratio":0.222399,"inputTokens":44480,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.463,"originalCredits":3.078,"afterCompact":false},{"index":129,"time":"22:51","ratio":0.224043,"inputTokens":44809,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.772,"originalCredits":2.215,"afterCompact":false},{"index":130,"time":"22:51","ratio":0.224373,"inputTokens":44875,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.961,"originalCredits":2.452,"afterCompact":false},{"index":131,"time":"22:52","ratio":0.224954,"inputTokens":44991,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.801,"originalCredits":3.501,"afterCompact":false},{"index":132,"time":"22:52","ratio":0.227122,"inputTokens":45424,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.995,"originalCredits":2.494,"afterCompact":false},{"index":133,"time":"22:52","ratio":0.227694,"inputTokens":45539,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.982,"originalCredits":2.477,"afterCompact":false},{"index":134,"time":"22:53","ratio":0.228215,"inputTokens":45643,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.809,"originalCredits":2.261,"afterCompact":false},{"index":135,"time":"22:53","ratio":0.228423,"inputTokens":45685,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.816,"originalCredits":2.27,"afterCompact":false},{"index":136,"time":"22:53","ratio":0.228603,"inputTokens":45721,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.836,"originalCredits":2.295,"afterCompact":false},{"index":137,"time":"22:53","ratio":0.228827,"inputTokens":45765,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.808,"originalCredits":2.26,"afterCompact":false},{"index":138,"time":"22:53","ratio":0.229911,"inputTokens":45982,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.91,"originalCredits":2.387,"afterCompact":false},{"index":139,"time":"22:54","ratio":0.230445,"inputTokens":46089,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.9,"originalCredits":2.376,"afterCompact":false},{"index":140,"time":"22:54","ratio":0.230674,"inputTokens":46135,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.816,"originalCredits":2.271,"afterCompact":false},{"index":141,"time":"22:54","ratio":0.231253,"inputTokens":46251,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.863,"originalCredits":2.329,"afterCompact":false},{"index":142,"time":"22:54","ratio":0.231622,"inputTokens":46324,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.843,"originalCredits":2.304,"afterCompact":false},{"index":143,"time":"22:54","ratio":0.232001,"inputTokens":46400,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.894,"originalCredits":2.367,"afterCompact":false},{"index":144,"time":"22:55","ratio":0.232235,"inputTokens":46447,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.828,"originalCredits":2.286,"afterCompact":false},{"index":145,"time":"22:55","ratio":0.232434,"inputTokens":46487,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.823,"originalCredits":2.279,"afterCompact":false},{"index":146,"time":"22:55","ratio":0.232537,"inputTokens":46507,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.817,"originalCredits":2.271,"afterCompact":false},{"index":147,"time":"22:55","ratio":0.232854,"inputTokens":46571,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.851,"originalCredits":2.314,"afterCompact":false},{"index":148,"time":"22:55","ratio":0.233204,"inputTokens":46641,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.024,"originalCredits":2.53,"afterCompact":false},{"index":149,"time":"22:56","ratio":0.2344,"inputTokens":46880,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.366,"originalCredits":2.957,"afterCompact":false},{"index":150,"time":"22:56","ratio":0.236052,"inputTokens":47210,"outputTokens":null,"usageSource":"transcript-ratio","credits":2,"originalCredits":2.499,"afterCompact":false},{"index":151,"time":"22:56","ratio":0.236338,"inputTokens":47268,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.974,"originalCredits":2.468,"afterCompact":false},{"index":152,"time":"22:57","ratio":0.23672,"inputTokens":47344,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.345,"originalCredits":2.932,"afterCompact":false},{"index":153,"time":"22:57","ratio":0.23878,"inputTokens":47756,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.199,"originalCredits":2.748,"afterCompact":false},{"index":154,"time":"22:58","ratio":0.239441,"inputTokens":47888,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.9,"originalCredits":2.375,"afterCompact":false},{"index":155,"time":"22:58","ratio":0.239608,"inputTokens":47922,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.888,"originalCredits":2.36,"afterCompact":false},{"index":156,"time":"22:58","ratio":0.24014,"inputTokens":48028,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.205,"originalCredits":2.757,"afterCompact":false},{"index":157,"time":"22:58","ratio":0.240834,"inputTokens":48167,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.26,"originalCredits":2.826,"afterCompact":false},{"index":158,"time":"22:58","ratio":0.242094,"inputTokens":48419,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.303,"originalCredits":2.879,"afterCompact":false},{"index":159,"time":"22:59","ratio":0.242949,"inputTokens":48590,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.996,"originalCredits":2.495,"afterCompact":false},{"index":160,"time":"22:59","ratio":0.243431,"inputTokens":48686,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.984,"originalCredits":2.48,"afterCompact":false},{"index":161,"time":"23:00","ratio":0.24366,"inputTokens":48732,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.296,"originalCredits":2.87,"afterCompact":false},{"index":162,"time":"23:00","ratio":0.245023,"inputTokens":49005,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.994,"originalCredits":2.492,"afterCompact":false},{"index":163,"time":"23:00","ratio":0.245742,"inputTokens":49148,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.021,"originalCredits":2.526,"afterCompact":false},{"index":164,"time":"23:01","ratio":0.246107,"inputTokens":49221,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.938,"originalCredits":2.422,"afterCompact":false},{"index":165,"time":"23:01","ratio":0.246439,"inputTokens":49288,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.01,"originalCredits":2.513,"afterCompact":false},{"index":166,"time":"23:01","ratio":0.246693,"inputTokens":49339,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.989,"originalCredits":2.486,"afterCompact":false},{"index":167,"time":"23:01","ratio":0.246949,"inputTokens":49390,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.98,"originalCredits":2.476,"afterCompact":false},{"index":168,"time":"23:01","ratio":0.247861,"inputTokens":49572,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.08,"originalCredits":2.6,"afterCompact":false},{"index":169,"time":"23:02","ratio":0.248385,"inputTokens":49677,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.084,"originalCredits":2.605,"afterCompact":false},{"index":170,"time":"23:02","ratio":0.248954,"inputTokens":49791,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.004,"originalCredits":2.505,"afterCompact":false},{"index":171,"time":"23:02","ratio":0.249156,"inputTokens":49831,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.012,"originalCredits":2.515,"afterCompact":false},{"index":172,"time":"23:02","ratio":0.24942,"inputTokens":49884,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.021,"originalCredits":2.526,"afterCompact":false},{"index":173,"time":"23:02","ratio":0.249698,"inputTokens":49940,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.972,"originalCredits":2.464,"afterCompact":false},{"index":174,"time":"23:03","ratio":0.250436,"inputTokens":50087,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.024,"originalCredits":2.53,"afterCompact":false},{"index":175,"time":"23:03","ratio":0.251184,"inputTokens":50237,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.034,"originalCredits":2.543,"afterCompact":false},{"index":176,"time":"23:03","ratio":0.251754,"inputTokens":50351,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.258,"originalCredits":2.822,"afterCompact":false},{"index":177,"time":"23:03","ratio":0.252393,"inputTokens":50479,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.975,"originalCredits":2.469,"afterCompact":false},{"index":178,"time":"23:04","ratio":0.252869,"inputTokens":50574,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.263,"originalCredits":2.828,"afterCompact":false},{"index":179,"time":"23:04","ratio":0.253487,"inputTokens":50697,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.997,"originalCredits":2.497,"afterCompact":false},{"index":180,"time":"23:04","ratio":0.253654,"inputTokens":50731,"outputTokens":null,"usageSource":"transcript-ratio","credits":1.996,"originalCredits":2.494,"afterCompact":false},{"index":181,"time":"23:04","ratio":0.253815,"inputTokens":50763,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.032,"originalCredits":2.54,"afterCompact":false},{"index":182,"time":"23:05","ratio":0.254045,"inputTokens":50809,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.09,"originalCredits":2.613,"afterCompact":false},{"index":183,"time":"23:05","ratio":0.25444,"inputTokens":50888,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.028,"originalCredits":2.535,"afterCompact":false},{"index":184,"time":"23:05","ratio":0.254614,"inputTokens":50923,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.033,"originalCredits":2.541,"afterCompact":false},{"index":185,"time":"23:05","ratio":0.254936,"inputTokens":50987,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.044,"originalCredits":2.555,"afterCompact":false},{"index":186,"time":"23:06","ratio":0.255285,"inputTokens":51057,"outputTokens":null,"usageSource":"transcript-ratio","credits":3.201,"originalCredits":4.001,"afterCompact":false},{"index":187,"time":"23:06","ratio":0.258084,"inputTokens":51617,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.09,"originalCredits":2.612,"afterCompact":false},{"index":188,"time":"23:07","ratio":0.258997,"inputTokens":51799,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.364,"originalCredits":2.956,"afterCompact":false},{"index":189,"time":"23:07","ratio":0.259643,"inputTokens":51929,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.044,"originalCredits":2.555,"afterCompact":false},{"index":190,"time":"23:07","ratio":0.259982,"inputTokens":51996,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.109,"originalCredits":2.636,"afterCompact":false},{"index":191,"time":"23:07","ratio":0.261176,"inputTokens":52235,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.238,"originalCredits":2.798,"afterCompact":false},{"index":192,"time":"23:08","ratio":0.262688,"inputTokens":52538,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.286,"originalCredits":2.858,"afterCompact":false},{"index":193,"time":"23:08","ratio":0.264024,"inputTokens":52805,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.28,"originalCredits":2.85,"afterCompact":false},{"index":194,"time":"23:08","ratio":0.264549,"inputTokens":52910,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.117,"originalCredits":2.646,"afterCompact":false},{"index":195,"time":"23:08","ratio":0.265454,"inputTokens":53091,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.581,"originalCredits":3.226,"afterCompact":false},{"index":196,"time":"23:08","ratio":0.266747,"inputTokens":53349,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.24,"originalCredits":2.8,"afterCompact":false},{"index":197,"time":"23:09","ratio":0.267253,"inputTokens":53451,"outputTokens":null,"usageSource":"transcript-ratio","credits":2.803,"originalCredits":3.504,"afterCompact":false}],"identity":{"sumAttributed":10080334,"billedInputTokens":10080334,"absDiff":0,"ok":true},"pluginVersion":"2.7.4","selfCmd":"\"C:\\Users\\Administrator\\.qoder-cn\\plugins\\cache\\qoder-marketplace\\qoder-credits-inspector\\2.7.4\\bin\\credits-inspector.cmd\" cli","linkHealth":{"matched":0,"requests":197,"coverage":0,"usageSource":"transcript-ratio","breakdown":{"proxy":0,"transcriptTokens":0,"transcriptRatio":197},"logRecords":0,"lastRecordAt":null,"recentRequests":0,"proxyErrors":null,"clientAbort":null,"clientAbortMaxMs":null,"upstreamRejected":null,"aborted":null,"truncated":null,"noUsage":null,"slowestMs":null,"supersededFailure":null},"subagents":{"scanned":true,"dir":"C:\\Users\\Administrator\\.qoder-cn\\projects\\D--Tally\\e54212bd-ee25-4392-b1ce-b2ac64200e4c\\subagents","probedPaths":["C:\\Users\\Administrator\\.qoder-cn\\projects\\D--Tally\\e54212bd-ee25-4392-b1ce-b2ac64200e4c\\subagents","C:\\Users\\Administrator\\.qoder-cn\\projects\\e54212bd-ee25-4392-b1ce-b2ac64200e4c\\subagents"],"reason":"ok","count":1,"items":[{"agentId":"a20ebefbaf53cb681","agentType":"Explore","description":"Find Android perf hotspots","toolUseId":"call_function_f77k2pvfj5oi_1","roundTrips":21,"billedInputTokens":1086609,"peakContextRatio":0.3711,"credits":33.677,"originalCredits":33.677,"error":null}],"totals":{"roundTrips":21,"billedInputTokens":1086609,"credits":33.677,"originalCredits":33.677},"combined":{"roundTrips":218,"billedInputTokens":11166943,"credits":412.619,"originalCredits":465.608}},"manual":null,"artifacts":{"report":"report.json","canvas":"去掉高级设置弹窗 并且确保没有任何功能受到高级设__e54212bd.canvas.tsx"}} as unknown as Report;

function human(n: number): string {
  if (!isFinite(n)) return "—";
  const abs = Math.abs(n);
  if (abs >= 1e9) return (n / 1e9).toFixed(2) + "B";
  if (abs >= 1e6) return (n / 1e6).toFixed(2) + "M";
  if (abs >= 1e3) return (n / 1e3).toFixed(1) + "K";
  return String(Math.round(n));
}

function pct(x: number): string {
  return (x * 100).toFixed(1) + "%";
}

// —— 可用性口径：把 report.availability 翻成人话，并决定某个数字该显示值、「≈」还是「—」——
const AVAIL_LABEL: Record<string, string> = {
  measured: "实测",
  derived: "推导",
  fallback: "回退",
  manual: "手工",
  unavailable: "不可用",
};

const SOURCE_LABEL: Record<string, string> = {
  "desktop-rich": "桌面端富转录",
  "ide-lite": "IDE 端精简转录",
  unknown: "来源未知",
};

function availOf(av: Availability | undefined, key: keyof Availability, dflt: Avail = "measured"): Avail {
  return (av?.[key] as Avail | undefined) ?? dflt;
}

/** 段标题旁的性质标注：实测不标（默认就是实测），其余标出来。 */
function availTag(av: Availability | undefined, key: keyof Availability, dflt: Avail = "measured"): string {
  const v = availOf(av, key, dflt);
  return v === "measured" ? "" : `（${AVAIL_LABEL[v]}）`;
}

/** 不可用的量显示「—」而不是 0：IDE 端的 0 是「读不到」，不是「没发生」。 */
function orDash(
  v: number,
  av: Availability | undefined,
  key: keyof Availability,
  fmt: (n: number) => string = String
): string {
  return availOf(av, key) === "unavailable" ? "—" : fmt(v);
}

function kindLabel(kind: string): string {
  switch (kind) {
    case "read":
      return "读取";
    case "write":
      return "写入";
    case "search":
      return "搜索";
    case "shell":
      return "命令";
    default:
      return "其他";
  }
}

function shortTime(iso: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  if (isNaN(d.getTime())) return String(iso);
  const p = (v: number) => String(v).padStart(2, "0");
  return `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

export default function SessionTokensReport() {
  if (!REPORT) {
    return (
      <ReportShell width="wide" ariaLabel="会话 token 消耗截析">
        <Stack gap="component">
          <H1>会话 token 消耗截析</H1>
          <Text tone="secondary">报告数据尚未注入。请在会话中触发一次 Stop 钩子，或运行 CLI 生成 report.json。</Text>
        </Stack>
      </ReportShell>
    );
  }

  const r = REPORT;
  const s = r.session;
  const c = r.context;
  const t = r.totals;
  const av = r.availability;
  const manual = r.manual ?? null;
  const sourceLabel = SOURCE_LABEL[r.source ?? "unknown"] ?? "来源未知";
  // 有没有 usage 决定整份报告是「真值/推导」还是「一律 —」。手工回填的 credits 不算有 usage，
  // 否则下面按 ratio 推导的图表会照画一堆 0。
  const hasUsage = availOf(av, "roundTrips") === "measured";
  const manualCredits = manual?.credits ?? null;

  // 报告里出现的命令一律用数据层注入的插件入口（Windows 上是自带启动器的绝对路径，免装 Node）。
  // 旧报告没有这个字段时回退原写法，不比改动前更差。
  const CLI = r.selfCmd || "node scripts/cli.mjs";

  // credits 覆盖范围：credits 与「计费输入总量」并排放在头部，读者一除就得到单价。
  // 混合会话里 credits 只来自转录路径的那几笔（实测某会话 413 笔里只有 1 笔带 credits），
  // 部分覆盖不说出来 = 把局部真值当全量展示。
  const cov = r.creditsCoverage ?? null;
  const covPartial = !!(cov && !cov.full && cov.roundTrips > 0);
  const covNote = covPartial ? ` · 仅覆盖 ${cov!.trips}/${cov!.roundTrips} 笔往返（占计费输入 ${pct(cov!.tokenShare)}）` : "";

  // 缓存命中：代理记录里一直带着 cachedTokens，此前采集了却从不呈现。
  const cachedMeasured = availOf(av, "cachedTokens") === "measured";
  const cachedText = cachedMeasured
    ? `输入 ${human(t.billedInputTokens)}，其中缓存命中 ${human(t.cachedTokens ?? 0)}（${pct(t.cachedShare ?? 0)}，${t.cachedTrips ?? 0} 笔往返带缓存）——供应商对重复叠加的前缀打折，故按 token 数的节省大于按计费的节省。`
    : "";

  // 代理告警只在「失败记录仍然成立」时才报：status.json 只写不清，陈旧失败会把用户推去改
  // 本来正确的 Base URL，越修越坏；而同一份报告里的 lastRecordAt / matched 是它在跑的硬证据。
  const proxyAlarm = r.proxy?.status && !r.proxy.statusSuperseded ? r.proxy.status : null;
  const proxyAlive = !proxyAlarm && (r.proxy?.logRecords ?? 0) > 0;

  // 官方 UI 一场会话扣费 = 主链 + 子代理，故有子代理时 headline 必须给 combined，否则比 UI 少一截
  const creditScope =
    r.subagents && r.subagents.count > 0
      ? {
          credits: r.subagents.combined.credits,
          note: `主链 ${t.credits} + 子代理 ${r.subagents.totals.credits} · 原始 ${r.subagents.combined.originalCredits}`,
        }
      : { credits: t.credits, note: `原始 ${t.originalCredits}（实测）` };

  const headline: MetricItem[] = [
    {
      label: "计费输入总量",
      value: hasUsage ? human(t.billedInputTokens) : "—",
      description: hasUsage
        ? availOf(av, "tokens") === "measured"
          ? `Σ prompt_tokens（实测真值）${covPartial ? ` · 覆盖全部 ${cov!.roundTrips} 笔往返` : ""}`
          : `Σ 上下文 × 往返${availTag(av, "tokens", "derived")}${covPartial ? ` · 覆盖全部 ${cov!.roundTrips} 笔往返` : ""}`
        : "转录无 usage",
    },
    {
      label: "当前上下文",
      value: hasUsage ? human(t.netContextTokens) : "—",
      description: hasUsage
        ? `峰值 ${pct(c.peakContextRatio)}${s.compactions ? "（压缩后起算）" : ""}`
        : "转录无 usage",
    },
    {
      label: "重发放大",
      value: hasUsage ? `${t.amplification}×` : "—",
      description: `往返 ${hasUsage ? `${s.roundTrips} 次` : "—"}`,
    },
    {
      label: "Credits",
      // 代理路径（自定义模型）token 是实测真值但 credits 无来源：hasUsage 为真也要显示「—」，
      // 否则 t.credits=0 会被读成「这次没花钱」。
      value:
        manualCredits != null
          ? `${manualCredits}`
          : hasUsage && availOf(av, "credits") !== "unavailable"
            ? `${creditScope.credits}`
            : "—",
      description:
        manualCredits != null
          ? `官方 UI 手工录入 · 本地 ${creditScope.credits}`
          : hasUsage && availOf(av, "credits") !== "unavailable"
            ? `${creditScope.note}${covNote}`
            : r.usageSource === "proxy" || r.usageSource === "transcript-tokens" || r.usageSource === "mixed"
              ? "自定义模型（BYOK）不经 Qoder 计费网关，无 credits 真值"
              : hasUsage
                ? "转录带 usage 但没有 credits 字段，本地无计费真值"
                : "本地不可用，见下方告警",
    },
  ];

  const pieData = r.byCategory.map((x) => ({ label: x.label, value: x.tokens }));

  // 系统提示词是报告里少数「用户能直接动」的一项：它每轮被完整重发，总量 = 每请求规模 × 往返数，
  // 而它的大小由装了多少插件与技能决定。占比小时不必啰嗦。
  const sysCat = r.byCategory.find((x) => x.key === "system");
  const sysNote =
    hasUsage && sysCat && sysCat.share >= 0.1
      ? ` 系统提示词占 ${pct(sysCat.share)}（${human(c.systemPromptTokens)}/请求 × ${s.roundTrips} 次往返 = ${human(sysCat.tokens)}）：它每轮都被完整重发，大小由你装了多少插件与技能决定，精简技能能直接压低这一项——本插件自己的技能描述也常驻在里面（约 170 token）。`
      : "";

  const tools = r.byTool.slice(0, 8);
  const toolCategories = tools.map((x) => x.tool);
  const toolSeries = [{ name: "重发 tokens", data: tools.map((x) => x.tokens) }];
  // 「单次」= 平均每次调用带来的重发 token。总量榜会埋掉次数少但每次极贵的工具：
  // 实测 Read 只 29 次却吃 335 万，单次是 Edit 的 2.6 倍。
  const toolRows = tools.map((x) => [
    x.tool,
    human(x.tokens),
    pct(x.share),
    String(x.calls),
    x.perCall == null ? "—" : human(x.perCall),
  ]);

  const files = r.byFile.slice(0, 20);
  const fileRows = files.map((f) => [
    f.label,
    kindLabel(f.kind),
    human(f.billed),
    pct(f.share),
    f.perRead == null ? "—" : human(f.perRead),
    String(f.trips),
    String(f.reads),
  ]);

  const byReq = r.byRequest ?? [];
  const reqLabels = byReq.map((x, i) => x.time || `#${x.index ?? i + 1}`);
  const reqInputs = byReq.map((x) => x.inputTokens);
  const reqCredits = byReq.map((x) => x.credits);
  // credits 只在覆盖全部往返时才画曲线：部分覆盖（BYOK 混合会话实测 413 笔里 1 笔有 credits）
  // 画出来是一地零，既读不出形状，还会暗示「其余往返没花钱」。
  const showCreditsChart = hasUsage && !covPartial && availOf(av, "credits") !== "unavailable";

  // 按类别下钻：类别小计行（accent/neutral）+ 其工具/文件明细行（default），用 rowTone 分组着色。
  const catDetail = r.byCategoryDetail ?? [];
  const detailRows: string[][] = [];
  const detailTones: ("accent" | "neutral" | "default")[] = [];
  for (const cc of catDetail) {
    const hasKids = cc.children.length > 0;
    detailRows.push([cc.label, "—", hasKids ? "小计" : "（整体，无工具/文件归属）", human(cc.tokens), pct(cc.share), "100%", "—"]);
    detailTones.push(hasKids ? "accent" : "neutral");
    for (const k of cc.children) {
      detailRows.push(["", k.tool || "—", k.label, human(k.tokens), pct(k.share), pct(k.catShare), String(k.trips)]);
      detailTones.push("default");
    }
  }

  // 子代理账：Agent 派发的子代理消耗不在主链里，单独一段呈现（无子代理则整段不渲染）。
  const sub = r.subagents;
  const subItems = sub?.items ?? [];
  const subRows: string[][] = [];
  const subTones: ("accent" | "default")[] = [];
  for (const a of subItems) {
    subRows.push([
      a.description || a.agentId,
      a.agentType || "—",
      String(a.roundTrips),
      human(a.billedInputTokens),
      pct(a.peakContextRatio),
      String(a.credits),
      String(a.originalCredits),
      a.error || "—",
    ]);
    subTones.push("default");
  }
  if (sub && subItems.length > 0) {
    subRows.push([
      "合计（主链 + 子代理）",
      "—",
      String(sub.combined.roundTrips),
      human(sub.combined.billedInputTokens),
      "—",
      String(sub.combined.credits),
      String(sub.combined.originalCredits),
      `主链 ${t.credits} / 子代理 ${sub.totals.credits}`,
    ]);
    subTones.push("accent");
  }

  // 压缩单笔成本：输入/摘要一律取数据层归一后的生效值（有代理实测就是实测，否则是客户端自估），
  // 并用「口径」列把两者分开——混着显示会让自估值被当成实测。
  const ccost = r.compactionCost;
  const ccItems = ccost?.items ?? [];
  const compactRows: string[][] = ccItems.map((e) => [
    `#${e.index}`,
    shortTime(e.at),
    e.trigger || "—",
    e.effectiveInputTokens == null ? "—" : human(e.effectiveInputTokens),
    e.effectiveOutputTokens == null ? "—" : human(e.effectiveOutputTokens),
    e.nextInputTokens == null ? "—" : human(e.nextInputTokens),
    e.savedTokens == null ? "—" : human(e.savedTokens),
    e.proxy && e.proxy.ms != null ? `${Math.round(e.proxy.ms / 1000)}s` : "—",
    e.proxy ? "实测" : "自估",
  ]);

  // IDE 端仅剩的真值：工具调用次数与文件读取次数（不依赖 usage，两种转录都写 tool_use 块）。
  const residueRows: string[][] = [];
  if (!hasUsage) {
    for (const x of r.byTool.filter((v) => v.calls > 0).sort((a, b) => b.calls - a.calls).slice(0, 15)) {
      residueRows.push([x.tool, "工具", String(x.calls), "—", "—"]);
    }
    for (const f of r.byFile.filter((v) => v.reads > 0).sort((a, b) => b.reads - a.reads).slice(0, 15)) {
      residueRows.push([f.label, kindLabel(f.kind), "—", String(f.reads), String(f.trips)]);
    }
  }

  // A1 三值：一次带 usage 的往返都没有时 0 <= max(2,0) 恒成立，会把「没数据」判成「校验通过」，
  // 故 breakdown.mjs 在 reqCount===0 时给 null；这里必须显示「不适用」而不是绿色通过。
  const identityText =
    r.identity.ok == null
      ? "恒等式 A1 不适用（本转录没有一次带 usage 的往返）。"
      : r.identity.ok
        ? `归因覆盖 ${pct(t.coverage)}${availTag(av, "categoryShare", "derived")}，恒等式 A1 通过（|Δ|=${r.identity.absDiff}）。`
        : `归因覆盖 ${pct(t.coverage)}，恒等式 A1 未通过（|Δ|=${r.identity.absDiff}）。`;
  // 窗口读不到时是静默回退的 200000，而所有 token 数字都乘它 —— 必须显式标 ≈ 与来源。
  const cwIsFallback = availOf(av, "contextWindow") === "fallback";
  const cwText = cwIsFallback ? `≈${human(c.contextWindow)}（回退值）` : human(c.contextWindow);
  // 当前占用头条：以最新上下文（currentContextTokens）为准；段内单调递增 ⇒ 旧版峰值与当前恒等，故合并为一条。
  const curCtx = c.currentContextTokens ?? c.peakContextTokens;
  const netAdv = c.netUserAdvice || c.peakUserAdvice || c.peakAdvice || null;
  const limitSrcLabel =
    c.userContextLimitSource === "manual" ? "手工"
    : c.userContextLimitSource === "config" ? "配置"
    : c.userContextLimitSource === "derived" ? "实测反推"
    : "默认";
  // 阈值来源非 manual/config/derived ⇒ 用的是内置兜底 200K，不是用户在 Qoder 设的真值，需显式提示如何改。
  const limitIsDefault = c.userContextLimitSource !== "manual" && c.userContextLimitSource !== "config" && c.userContextLimitSource !== "derived";
  // 上下文对比表：把旧版挤成一段小字的「界面显示 / 自动压缩实况 / 历史高点」拆成可扫读的行，无数据不占位。
  const ctxRows: string[][] = [];
  if (c.userContextLimit != null && Number.isFinite(c.contextWindow)) {
    ctxRows.push(
      c.contextWindow > c.userContextLimit
        ? ["Qoder 界面进度条", pct(c.netWindowRatio ?? c.peakContextRatio), `按模型物理窗口 ${cwText} 算，比你真实占比低约 ${(c.contextWindow / c.userContextLimit).toFixed(1)} 倍——界面显得偏空、有迷惑性，别信它`]
        : ["Qoder 界面进度条", pct(c.netWindowRatio ?? c.peakContextRatio), `按模型窗口 ${cwText} 算，与你实设上限一致，显示无偏差`],
    );
  }
  if (c.observedAutoCompactions != null && c.observedAutoCompactions > 0 && c.observedAutoTriggerTokens != null) {
    ctxRows.push(["自动压缩实况", `自动 ${c.observedAutoCompactions} 次`, `触发点在 ~${human(c.observedAutoTriggerTokens)}（窗口的 ${pct(c.autoTriggerRatio ?? 0)}）`]);
  } else if (s.compactions > 0) {
    ctxRows.push(["压缩实况", `手动 ${s.compactions} 次`, "本场未见自动压缩，均为你手动触发"]);
  }
  if (c.peakSessionNotable) {
    ctxRows.push(["压缩前历史高点", `${pct(c.peakSessionRatio ?? 0)}（${human(c.peakSessionTokens ?? 0)}）`, "本场曾达到的最高占用"]);
  }

  // 链路健康度：把 --request-log 的逐笔归因压成一行结论（明细属于排障，留在 CLI）。
  // 分两档：本会话确实走在代理链路上（proxy/mixed）才印「最近 N 笔」的失败统计与排障命令；
  // token 全来自转录的会话里，那些统计说的是别的会话，印成 warning + 命令是噪音，只留覆盖率与最近记录时间。
  // 纯官方模型用户从没配过代理，整行不渲染。
  const lhRaw = r.linkHealth ?? null;
  const lh = lhRaw && (r.proxy?.configured || lhRaw.matched > 0) ? lhRaw : null;
  const lhOnPath = !!lh && (lh.matched > 0 || lh.usageSource === "proxy" || lh.usageSource === "mixed");
  const lhErrors = lh ? lh.proxyErrors ?? 0 : 0;
  const lhBad = lhOnPath && lhErrors > 0;
  const lhTone: "info" | "warning" = lhBad ? "warning" : "info";
  // 三档拆分一行说清：代理实测 / 转录 input_tokens / 转录 ratio×window 各多少笔。
  // 旧报告（v3）无 breakdown 字段时退回到只报 matched。
  const lhBd = lh?.breakdown ?? null;
  const lhBdText = lhBd
    ? `拆分：代理 ${lhBd.proxy} 笔 · 转录 input_tokens ${lhBd.transcriptTokens} 笔 · 转录 ratio×窗口 ${lhBd.transcriptRatio} 笔`
    : "";
  const lhSrcNote = !lh
    ? ""
    : lh.usageSource === "proxy"
      ? "：全部为供应商实测"
      : lh.usageSource === "transcript-tokens"
        ? "：本会话 token 全来自转录 input_tokens（BYOK，代理未在链路上）"
        : lh.usageSource === "transcript-ratio"
          ? "：本会话 token 由 ratio×窗口推导（官方模型）"
          : lh.usageSource === "mixed"
            ? "：多源混合，以下拆分列为准"
            : lh.usageSource === "transcript"
              ? "：本会话 token 全部来自转录，代理不在链路上"
              : "";
  const lhText = !lh
    ? ""
    : [
        lh.requests > 0
          ? `代理覆盖 ${lh.matched}/${lh.requests} 笔往返（${pct(lh.coverage)}）${lhSrcNote}`
          : "本会话没有带 usage 的往返，代理无从覆盖",
        lhBdText,
        lh.lastRecordAt ? `代理最近记录 ${shortTime(lh.lastRecordAt)}` : proxyAlive ? "代理有记录但无时间戳" : "代理从未记到流量",
        lhOnPath && lh.recentRequests
          ? `最近 ${lh.recentRequests} 笔：代理失败 ${lh.proxyErrors} · 上游报错 ${lh.upstreamRejected} · 客户端提前断开 ${lh.aborted} · 成功但无 usage ${lh.noUsage}${
              lh.slowestMs != null ? ` · 最慢 ${Math.round(lh.slowestMs / 1000)}s` : ""
            }`
          : lhOnPath
            ? "请求诊断日志为空（运行中的代理是旧版，或还没记到）"
            : "",
        lhBad ? `有「代理失败」= 请求没出得去或代理自己抛了，跑 ${CLI} --request-log 看归因` : "",
        !lhOnPath && lhErrors > 0 ? `代理另有 ${lhErrors} 笔失败，属于走代理的那些会话` : "",
        lh.supersededFailure
          ? `${shortTime(lh.supersededFailure.at ?? null)} 那条「拉起失败（${lh.supersededFailure.error}）」已被之后的流量推翻，无需处理`
          : "",
      ]
        .filter(Boolean)
        .join("。") + "。";

  return (
    <ReportShell width="wide" ariaLabel="会话 token 消耗截析">
      <Stack gap="sectionCompact">
        <header>
          <Stack gap="component">
            <H1>会话 token 消耗截析</H1>
            <Text tone="secondary">
              {s.model || "未知模型"}
              {s.modelSource === "manual" ? "（手工录入）" : ""} · {sourceLabel} · 会话{" "}
              {String(s.id || "").slice(0, 8)}
              {s.title ? `「${s.title}」` : ""} · {shortTime(s.startedAt)} →{" "}
              {shortTime(s.endedAt)} · 压缩{" "}
              {availOf(av, "compactions") === "unavailable" ? "—" : `${s.compactions} 次`}
              {r.usageSource ? ` · usage 来源 ${
                r.usageSource === "proxy"
                  ? "代理实测"
                  : r.usageSource === "transcript-tokens"
                    ? "转录 input_tokens"
                    : r.usageSource === "transcript-ratio"
                      ? "转录 ratio×窗口"
                      : r.usageSource === "mixed"
                        ? "多源混合"
                        : "转录"
              }` : ""}
              {r.pluginVersion ? ` · v${r.pluginVersion}` : ""} · schema v{r.schemaVersion}
            </Text>
            <MetricsGrid variant="header" columns={4} items={headline} />
          </Stack>
        </header>

        {!hasUsage && r.source === "desktop-rich" && (
          <Callout tone="danger" title="本报告数值不可用：自定义模型（BYOK）不经 Qoder 计费网关">
            转录是桌面端富布局，但 assistant entry 里没有 message.usage——自定义模型（如千问
            tokenplan）的响应不经 Qoder 计费网关，credits / context_usage_ratio 无来源，提供商返回的
            usage 客户端也不落盘（已实测扫过 ~/.qoder-cn、~/.qoder、~/.qoder-cli 与 %APPDATA%\QoderCN）。
            本地补救（改一个配置文件即可，免装 Node、之后全自动）：编辑 {"`~/.qoder-credits-proxy/config.json`"}，
            把 {"`upstream`"} 填成你的供应商根地址（= Base URL 去掉结尾 /v1），再把自定义模型 Base URL 的 host:port
            换成 {`127.0.0.1:${r.proxy?.port ?? 49787}`}（路径保留），新开一个会话即自动拉起代理、按 message.id
            精确 join 出实测 token（credits 仍无真值）。装了 Node 也可用 {"`--setup-proxy`"} / {"`--check-proxy`"} 一步到位。
            手工回填通道同样可用：
            {"`.qoder-credits/overrides/<sessionId>.json`"}。
          </Callout>
        )}

        {!hasUsage && r.source !== "desktop-rich" && (
          <Callout tone="danger" title="本报告数值不可用：转录不含 message.usage">
            这是 {sourceLabel}（IDE 端客户端）。它的转录只写 session_meta / user / assistant / progress 四种 entry，
            message.usage 整个字段不存在，也不落到本地任何其它文件（已实测扫过 ~/.qoder-cn、~/.qoder、
            ~/.qoder-cli 与 %APPDATA%\QoderCN）。因此 Credits、token 与各类占比一律显示「—」而不是 0 ——
            0 会被误读成「这次没花钱」。真值只有官方 UI 有：把它填进{" "}
            {"`.qoder-credits/overrides/<sessionId>.json`"} 后重跑，上方会出现「官方 UI 真值」一段并与本地并列对账。
          </Callout>
        )}

        {manual && (
          <Callout tone="success" title="官方 UI 真值（手工录入，未覆盖任何本地数字）">
            Credits {manual.credits ?? "—"} · 原价 {manual.originalCredits ?? "—"}
            {manual.model ? ` · 模型 ${manual.model}` : ""}
            {manual.durationMin != null ? ` · 时长 ${manual.durationMin} min` : ""}
            {manual.startedAt ? ` · ${shortTime(manual.startedAt)}` : ""}
            {manual.localCoverage != null
              ? ` · 本地${manual.localScope === "combined" ? "合计（主链+子代理）" : "主链"} ${manual.localCredits ?? t.credits}，覆盖 ${pct(manual.localCoverage)}`
              : " · 本地无 usage，无法对账"}
            {manual.note ? `。备注：${manual.note}` : ""}
          </Callout>
        )}

        {sub && sub.count === 0 && sub.reason && sub.reason !== "no-dir" && (
          <Callout tone="warning" title={`子代理账未汇总（${sub.reason}）`}>
            探测过的候选目录：{(sub.probedPaths ?? []).join("  |  ") || "（无）"}
          </Callout>
        )}

        {proxyAlarm && (
          <Callout tone="warning" title={`代理自动启动失败（${proxyAlarm.error}）`}>
            {proxyAlarm.error === "EADDRINUSE"
              ? `端口 ${proxyAlarm.port ?? "—"} 被占用，自定义模型将无法对话。请换一个空闲端口重启代理：${CLI} --setup-proxy --port <新端口>，并把模型 Base URL 改成新端口。`
              : `代理未就绪（${proxyAlarm.error}），自定义模型可能无法对话。请运行 ${CLI} --check-proxy 查看链路状态。`}
          </Callout>
        )}

        {r.proxy?.dormant && !proxyAlarm && (
          <Callout tone="info" title="代理长期空闲">
            代理已配置但超过 14 天没有记录到流量（可能你已改回官方模型）。如不再使用自定义模型，可运行{" "}
            {CLI} --stop-proxy 停用代理；保留也不影响官方模型。
          </Callout>
        )}

        {cwIsFallback && (
          <Callout tone="warning" title="上下文窗口为回退值 200K（未从 runtime-config / usage 反推 / ManualTruth 拿到真值）">
            本会话所有以窗口为分母的占比与「峰值建议」都可能偏大，而绝对 token 数（已改以 S 真值为底）不受影响。
            建议在 {"`.qoder-credits/overrides/<sessionId>.json`"} 里手工填 {"`contextWindow`"}（如 qwen3-max=1000000），或等一笔带 input_tokens+ratio 的往返写入转录后自动反推生效。
          </Callout>
        )}

        {hasUsage && netAdv && c.userContextLimit != null && (
          <Stack gap="component">
            <Callout
              tone={netAdv.tone}
              title={`你真实的上下文占用 ${pct(c.netUserRatio ?? c.peakUserRatio ?? 0)}（${human(curCtx)} / 阈值 ${human(c.userContextLimit)}・${limitSrcLabel}）`}
            >
              {netAdv.text}
              {limitIsDefault && (
                <Text tone="secondary">
                  {` ⚙ 这里的 ${human(c.userContextLimit)} 是插件内置默认值，不是你在 Qoder「模型管理」里设的真实上限（插件读不到那个设置）。想按真实阈值算：在 ~/.qoder-credits-proxy/config.json 填 "userContextLimit": <你的上限>（对所有会话生效），或对本会话在 .qoder-credits/overrides/<会话id>.json 填同名字段，重跑报告即生效。`}
                </Text>
              )}
            </Callout>
            {ctxRows.length > 0 && (
              <Table
                headers={["对比口径", "数值", "说明"]}
                rows={ctxRows}
                density="compact"
              />
            )}
          </Stack>
        )}

        {c.thresholdNotEnforced && (
          <Callout tone="warning" title="⚠ 自动压缩不会在你设的阈值触发（本条最重要）">
            你的模型物理窗口是 {cwText}，Qoder 的自动压缩要等上下文涨到窗口 ~85%（≈{human(Math.round(c.contextWindow * 0.85))}）才触发；
            你在模型管理里设的 {human(c.userContextLimit)} 上限远在其下，永远不会触发自动压缩。
            请照上面「你真实的上下文占用」那条，到点自己手动压缩，别等它自动压。
          </Callout>
        )}

        {lh && (
          <Callout tone={lhTone} title="链路健康度">
            {lhText}
          </Callout>
        )}

        <Callout tone="info" title="度量口径">
          计费输入总量逐笔锁定真值（优先级：代理 promptTokens &gt; 转录 usage.input_tokens &gt; ratio{availTag(av, "contextRatio")} × {cwText}
          {cwIsFallback ? "，未拿到真窗口、全部 token 数字随之带 ≈" : ""}）；各类别/文件按块估算规模比例分摊
          {availTag(av, "categoryShare", "derived")}。{identityText}
          {cachedText ? ` ${cachedText}` : ""}
          {covPartial
            ? ` Credits 只来自 ${cov!.trips}/${cov!.roundTrips} 笔往返（占计费输入 ${pct(cov!.tokenShare)}），其余往返走代理实测、不经 Qoder 计费，故不要拿 Credits 去除以计费输入总量算单价。`
            : ""}
        </Callout>

        {byReq.length > 0 && (
          <ReportSection
            title="逐请求明细（每一次往返）"
            description={
              showCreditsChart
                ? "每个 round-trip 的真实输入规模与 credits；曲线骤降处为上下文压缩重置（顶部四项为会话累计，此处为每一次）"
                : `每个 round-trip 的真实输入规模；曲线骤降处为上下文压缩重置。credits 曲线未画：本会话只有 ${cov?.trips ?? 0}/${cov?.roundTrips ?? byReq.length} 笔往返带 credits（其余走代理实测、不经 Qoder 计费），画出来是一地零。`
            }
            meta={`${byReq.length} 次往返 · 压缩 ${orDash(s.compactions, av, "compactions")} 次`}
            divided
          >
            {showCreditsChart ? (
              <ChartComparisonGrid>
                <ChartContainer title="每次输入 tokens" ariaLabel="每次输入 tokens">
                  <LineChart
                    categories={reqLabels}
                    series={[{ name: "输入 tokens", data: reqInputs, tone: "info" }]}
                    height={220}
                    valueFormatter={human}
                    ariaLabel="每次请求输入 tokens"
                  />
                </ChartContainer>
                <ChartContainer title="每次 credits" ariaLabel="每次 credits">
                  <LineChart
                    categories={reqLabels}
                    series={[{ name: "credits", data: reqCredits, tone: "warning" }]}
                    height={220}
                    ariaLabel="每次请求 credits"
                  />
                </ChartContainer>
              </ChartComparisonGrid>
            ) : (
              <ChartContainer title="每次输入 tokens" ariaLabel="每次输入 tokens">
                <LineChart
                  categories={reqLabels}
                  series={[{ name: "输入 tokens", data: reqInputs, tone: "info" }]}
                  height={220}
                  valueFormatter={human}
                  ariaLabel="每次请求输入 tokens"
                />
              </ChartContainer>
            )}
          </ReportSection>
        )}

        {hasUsage && ccItems.length > 0 && (
          <ReportSection
            title="压缩单笔成本（会话里最贵的那几笔调用）"
            description="每次压缩本身就是一笔普通模型调用：整份上下文当 prompt 进去、摘要当 completion 出来。此前报告只显示「压缩 N 次」，把单笔最贵的开销藏成了一个计数。「省下」= 压缩前规模 − 压缩后首轮实测输入（地板）。口径列：实测=能在代理日志里唯一对上的供应商真值；自估=客户端在压缩边界里写的前后规模。"
            meta={`${ccItems.length} 次 · 输入累计 ${human(ccost?.totals.preTokens ?? 0)} · 摘要累计 ${human(ccost?.totals.postTokens ?? 0)} · 累计省下 ${human(ccost?.totals.savedTokens ?? 0)} · 其中 ${ccost?.totals.measured ?? 0} 笔为供应商实测`}
            divided
          >
            <Table
              headers={["第几次", "时刻", "触发", "输入", "摘要输出", "压缩后首轮", "省下", "耗时", "口径"]}
              rows={compactRows}
              density="compact"
              stickyHeader
            />
          </ReportSection>
        )}

        {sub && subItems.length > 0 && (
          <ReportSection
            title="子代理账（Agent 派发）"
            description="子代理的每次往返只写进它自己的独立转录，不计入上方主链任何数字；官方 UI 的一场会话扣费 = 主链 + 各子代理。"
            meta={`${subItems.length} 个子代理 · 主链 ${t.credits} + 子代理 ${sub.totals.credits} = 合计 ${sub.combined.credits} Credits`}
            divided
          >
            <Table
              headers={["子代理", "类型", "往返", "计费输入", "峰值占比", "Credits", "原价", "备注"]}
              rows={subRows}
              rowTone={subTones}
              density="compact"
              stickyHeader
            />
          </ReportSection>
        )}

        {hasUsage && r.byCategory.length > 0 && (
          <ReportSection
            title="按类别占比"
            description={`会话计费输入 token 在各来源间的分布（完整划分，占比之和 = 100%）${sysNote}`}
            meta={human(t.billedInputTokens) + ` tokens${availTag(av, "categoryShare", "derived")}`}
            divided
          >
            <ChartContainer ariaLabel="按类别占比">
              <PieChart donut data={pieData} centerLabel="计费输入" valueFormatter={human} />
            </ChartContainer>
          </ReportSection>
        )}

        {hasUsage && catDetail.length > 0 && (
          <ReportSection
            title="按类别下钻（工具 / 文件路径）"
            description="每个类别的消耗再拆到工具与具体文件/路径：工具返回、工具调用可精确到路径，其余类别为整体（无文件归属）。数值均为重发计费 token。"
            meta={`占总额=占计费输入总量 · 占本类=占该类别 · 程数=存活往返累计${availTag(av, "fileShare", "derived")}`}
            divided
          >
            <Table
              headers={["类别", "工具", "文件 / 路径", "重发 tokens", "占总额", "占本类", "程数"]}
              rows={detailRows}
              rowTone={detailTones}
              density="compact"
              stickyHeader
            />
          </ReportSection>
        )}

        {hasUsage && tools.length > 0 && (
          <ReportSection
            title="按工具占比"
            description="各工具相关内容（调用参数 + 返回）重发累计的计费 token 占比（仅工具相关块，非完整划分，占比之和 < 100%）。「单次」= 平均每次调用带来的重发 token：总量榜会把「次数少但每次极贵」的工具埋掉，这一列专门把它捞出来。"
            meta={`token 占比${availTag(av, "toolShare", "derived")} · 调用次数为实测`}
            divided
          >
            <Stack gap="component">
              <ChartContainer ariaLabel="按工具占比">
                <BarChart horizontal categories={toolCategories} series={toolSeries} valueFormatter={human} ariaLabel="按工具占比" />
              </ChartContainer>
              <Table
                headers={["工具", "重发 tokens", "占比", "调用", "单次"]}
                rows={toolRows}
                density="compact"
                stickyHeader
              />
            </Stack>
          </ReportSection>
        )}

        {hasUsage && fileRows.length > 0 && (
          <ReportSection
            title="按文件占比"
            description="精确到路径/文件名：内容随上下文被重复发送累计的计费 token 占比（Top 20，仅可归因文件的块）。「单次读取」= 这个文件平均每次被读取最终烧掉多少（含此后每一程的重发）——读一次就烧掉十几万的文件，在按总量排序的榜上毫不起眼。"
            meta={`程数=存活往返累计 · 读取=返回次数（实测）${availTag(av, "fileShare", "derived")}`}
            divided
          >
            <Table
              headers={["文件", "种类", "重发 tokens", "占比", "单次读取", "程数", "读取"]}
              rows={fileRows}
              density="compact"
              stickyHeader
            />
          </ReportSection>
        )}

        {!hasUsage && residueRows.length > 0 && (
          <ReportSection
            title="工具调用与文件读取（计数为实测）"
            description="占比与 token 一律不可用，但 tool_use 块两种转录都写，所以「谁被调了几次、谁被读了几次」仍是真值 —— IDE 端不是一无所有。"
            meta={`${t.toolCalls ?? 0} 次工具调用${availTag(av, "toolCalls")} · ${t.fileReads ?? 0} 次文件读取${availTag(av, "fileReads")} · ${s.turns} 轮对话`}
            divided
          >
            <Table
              headers={["工具 / 文件", "种类", "调用", "读取", "程数"]}
              rows={residueRows}
              density="compact"
              stickyHeader
            />
          </ReportSection>
        )}
      </Stack>
    </ReportShell>
  );
}

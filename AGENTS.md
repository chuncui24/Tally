# Budget App - Android 预算管理应用

## 项目概述

这是一个 Android 原生预算管理应用，使用 Java 开发，帮助用户跟踪收支、管理资产账户、设置预算目标。

## 技术栈

- **语言**: Java
- **平台**: Android (原生应用)
- **数据库**: Room (SQLite)
- **架构**: MVVM (ViewModel + LiveData)
- **构建工具**: Gradle

## 核心功能模块

1. **交易记录** (Transaction)
   - 收入/支出记录
   - 分类管理
   - 关键词自动识别
   - 照片备份

2. **资产账户** (Asset Account)
   - 多账户管理
   - 自动资产跟踪
   - 账户余额计算

3. **预算管理** (Budget)
   - 预算设置
   - 预算历史
   - 超支提醒

4. **目标管理** (Goal)
   - 储蓄目标
   - 进度跟踪

5. **自动续费** (Auto Renewal)
   - 订阅管理
   - 续费提醒

6. **数据备份** (Backup)
   - WebDAV 云端备份
   - 自动同步功能
   - 本地导出/导入 (ZIP, CSV)
   - 第三方记账应用数据导入 (一木记账、蜜蜂记账)

## 项目结构

```
app/app/src/main/java/com/example/budgetapp/
├── database/           # 数据库实体和 DAO
│   ├── AppDatabase.java
│   ├── Transaction.java
│   ├── TransactionDao.java
│   ├── AssetAccount.java
│   ├── AssetAccountDao.java
│   ├── Goal.java
│   └── GoalDao.java
├── ui/                 # UI 界面
│   ├── MainActivity.java
│   ├── RecordFragment.java
│   ├── DetailsFragment.java
│   ├── BudgetFragment.java
│   ├── AssetsFragment.java
│   └── StatsFragment.java
├── viewmodel/          # ViewModel 层
│   └── FinanceViewModel.java
├── util/               # 工具类
│   ├── CategoryManager.java
│   ├── KeywordManager.java
│   ├── CurrencyUtils.java
│   └── AutoAssetManager.java
├── service/            # 后台服务
│   └── QuickAddTileService.java
├── entrytemplate/      # 记账模板校验与记录转换
├── savingplan/         # 存钱计划规则计算、事务管理与存取
├── assets/             # 资产每日真实快照与净资产口径
├── batch/              # 交易批量编辑、安全删除与撤销
├── BackupManager.java  # 备份管理
└── MyApplication.java  # Application 类
```

### 模板、存钱计划、资产快照与批量操作约定
- 新表自数据库 v39 起：`entry_templates`、`asset_snapshots`、`saving_plans`、`saving_plan_entries`；升级必须保留历史数据。
- 模板只预填并走普通记账确认，不自动入账；`EntryTemplateManager` 使用时间戳作为内部 `note`，避免触发旧版按备注匹配负债/借出账户的副作用。
- 存钱计划的真实转账只能走 `SavingPlanManager` 的事务路径：资产双边更新、生成 `type=2` 交易、写存取明细与计划状态必须同事务；只记进度时不得改资产。
- 资产快照按 `(accountId, snapshotDay)` 唯一，只记录真实采样；历史日不因后续调账而重写，多币种不混算。
- 批量编辑只允许安全文本/标记字段；批量删除必须经过 `BulkTransactionManager` 白名单并在同一事务回退资产，复杂账单跳过，禁止直接循环调用不更新余额的 `deleteTransaction`。
- 数据库 v40 的报销单（`reimbursement_claims/items/payouts/allocations`）只聚合已经存在于 `Transaction.reimbursedAmount` 的报销；整单到账及撤销必须走 `ReimbursementClaimManager` 单事务 FIFO 路径，不能重复记收入或重复加资产。已有账单的报销单禁止改币种；存在整单分摊的账单禁止直接移出。
- 数据库 v41 新增导入批次表 `import_batches/import_batch_items`；v42 为 `transactions` 增加独立统计排除位 `excludeFromStats`（默认 0）。新增迁移必须保留旧数据，导出架构到 `app/schemas/`。
- 导入预演只在解析阶段展示、不写库；确认后必须通过 `BackupManager.importBackupDataToDb(context, data, deduplicate, sourceInfo)` 在同一事务内写账单与批次。按批次撤销走 `ImportBatchManager.undoBatchSync`：只删除指纹未变化且通过 `BulkDeletePolicy` 等关联校验的账单；导入路径不改账户余额，撤销也不得反向加减资产。覆盖式恢复（WebDAV 整库覆盖/同步）必须清空导入批次。
- `excludeFromStats`（不计收支统计）与 `excludeFromBudget`（不计预算）必须独立：统计查询/循环与报表排除前者，`BudgetMath`、`MonthlyBudget` 与 `TodayBudgetWidget` 的预算查询只看后者；两者都不影响资产余额。复制交易、分期生成、撤销恢复和导入指纹都要保留这两个字段。
- 预算对比/年度视图的预算读取统一走 `MonthlyBudget.resolve`，实际支出口径走 `BudgetMath.spentInMonth`；沿用上月预算只写所选月份独立预算（仅总额模式），设为默认月预算只写 `monthly_budget`，详细分类预算不做按月沿用。
- 信用卡免息期计算统一走 `CreditCardInterestFreeCalculator`，账单日当天按本期账单保守处理；不包含银行宽限期，避免把估算值说成银行承诺。

### 识别与分类规则约定
- 默认识别规则集中在 `recognition/RecognitionRulePack.java`，只放支付/收款的强结果短语；不要加入“付款方式”“确认付款”等确认页字段。
- `KeywordManager.initDefaults()` 使用带版本的种子；已存在的关键词键（包括用户主动清空后的空集合）不得重新写回默认值。
- OCR 噪声只按整行过滤，不能做无条件 `contains` 删除，避免误删真实商户名；银行简称规范化必须保留已完整名称，并拒绝把无银行上下文的“平安保险”等改成银行。
- 分类兜底在 `recognition/DefaultCategoryRules.java`：用户规则 > 有效向量/明确模型分类 > 内置规则 > 泛化默认。内置规则不得改写收支类型，也不得返回用户当前未启用的分类。

## 关键约定

### 代码规范
- 使用 Java 8 特性
- 遵循 Android 开发最佳实践
- 数据库操作必须在后台线程执行
- UI 更新必须在主线程

### 数据库规范
- 所有实体类使用 Room 注解
- DAO 接口返回 LiveData 用于 UI 观察
- 数据库版本变更需要提供迁移策略

### UI 规范
- Fragment 用于主要界面
- Activity 用于独立功能页面
- 使用 Material Design 组件

### Miuix 与自动记账弹窗约定
- `MyApplication.onActivityStarted()` 会全局调用 `MiuixViewStyler.applyToActivity()`，会覆写透明 Activity 的根背景并重绘子 View。需要自定义半透明遮罩的弹窗 Activity（如 `AutoTrackConfirmActivity`）必须在 `applyToActivity()` 中跳过。
- `CustomHighlightEditText` 会在 `onAttachedToWindow()` 调用 `MiuixViewStyler.styleEditTextIfMiuix()`；需要无边框/自定义样式的输入框须设置 `editText.setTag(R.id.tag_miuix_text_styled, true)` 并清空背景。
- 弹窗内次级对话框优先使用 `MiuixDialogHelper`（如 `showTextInputDialog`）的 Compose Miuix 实现，不要直接用原生 `AlertDialog.Builder`，以保持明暗主题与玻璃效果一致。
- BottomSheet 遮罩层（`view_window_scrim`）与卡片容器（`card_window_container`）应为兄弟节点；拖拽、收起、展开动画只调整遮罩层 alpha，避免整张卡片跟着变透明。
- 保持 `window_confirm_transaction.xml` 原样，供 `QuickAddTileService` 和 `FloatingConfirmWindowHelper` 复用。
- 支付渠道词（`微信`、`支付宝`、`微信支付`、`零钱`、`零钱通`、`余额宝`、`花呗`、`银行卡`）需通过 `SampleFilter.isExcludedChannelCategory()` 排除，防止向量学习把渠道写入消费分类。

### WebDAV 自动同步规范
- 自动同步开关保存在 SharedPreferences (`webdav_prefs`, key: `webdav_auto_sync`)
- 使用 `BackupManager.triggerAutoUploadIfEnabled(Context)` 触发自动上传
- 自动上传在后台线程执行，不阻塞主线程
- 上传成功后自动保存备份时间戳 (`webdav_last_backup_time`)
- 上传失败静默处理，不打扰用户

#### 自动同步触发点
所有数据变更操作都已集成自动同步触发器：

**FinanceViewModel.java** (通过 ViewModel 的记账操作):
- `addTransaction()` - 普通手动记账
- `addTransactionWithAssetSync()` - AI 记账和带资产同步的记账
- `deleteTransaction()` - 删除交易
- `updateTransaction()` - 更新交易
- `updateTransactionWithAssetSync()` - 同步更新交易和资产
- `revokeTransaction()` - 撤回交易
- `addAsset()` / `updateAsset()` / `deleteAsset()` - 资产管理
- `insertGoal()` / `updateGoal()` / `deleteGoal()` / `setPriorityGoal()` - 目标管理
- `processAutoRenewal()` - 自动续费处理
- `transferAsset()` - 资产转移

**SelectToSpeakService.java** (无障碍自动记账):
- `saveToDatabase()` - 无障碍服务监听通知自动记账

**QuickAddTileService.java** (控制中心磁贴记账):
- `saveToDatabase()` - 快捷磁贴手动记账

**CategoryManager.java** (分类设置变更):
- `saveExpenseCategories()` / `saveIncomeCategories()` - 保存分类
- `saveSubCategories()` - 保存二级分类
- `setSubCategoryEnabled()` / `setDetailedCategoryEnabled()` - 分类开关

#### 实现细节
```java
// 在所有数据变更操作后调用
com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
```

该方法会：
1. 检查自动同步开关是否启用
2. 验证 WebDAV 配置是否完整
3. 在后台线程执行上传
4. 成功后保存备份时间戳
5. 失败时静默记录日志

## 开发流程

1. **需求分析**: 明确功能需求和验收标准
2. **设计方案**: 确定技术方案和实现路径
3. **编码实现**: 按照规范编写代码
4. **测试验证**: 功能测试和问题修复
5. **代码提交**: 提交代码并更新文档

> 不主动向上游仓库发起 PR，由开发者定期批量提交；本地 `build.cmd` 与 `gradle.properties` 不纳入 git 提交。

## 构建和运行

```bash
# 构建项目
gradlew build

# 安装到设备
gradlew installDebug

# 清理构建
gradlew clean
```

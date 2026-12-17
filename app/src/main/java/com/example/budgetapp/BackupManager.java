package com.example.budgetapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.ImportBatch;
import com.example.budgetapp.database.ImportBatchItem;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.ReimbursementClaimDao;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanEntry;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.importbatch.ImportBatchFingerprint;
import com.example.budgetapp.importbatch.ImportBatchManager;
import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

public class BackupManager {

    private static final String JSON_FILE_NAME = "backup_data.json";

    // ============================================================================================
    // ZIP 导出/导入 (JSON格式)
    // ============================================================================================
    public static void exportToZip(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();
        if (goals == null) goals = new ArrayList<>();
        Gson gson = new Gson();
        
        BackupData data = new BackupData(transactions, assets, goals);
        
        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;

        Map<String, List<String>> subMap = new HashMap<>();
        List<String> allCats = new ArrayList<>(expenseCats);
        allCats.addAll(incomeCats);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                subMap.put(parent, subs);
            }
        }
        data.subCategoryMap = subMap;

        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        List<String> ruleStrings = new ArrayList<>();
        for (AutoAssetManager.AssetRule rule : rules) {
            ruleStrings.add(rule.toString());
        }
        data.autoAssetRules = ruleStrings;

        AssistantConfig config = new AssistantConfig(context);
        BackupData.AssistantConfigData configData = new BackupData.AssistantConfigData();
        configData.enableAutoTrack = config.isEnabled();
//        configData.enableRefund = config.isRefundEnabled();
        configData.enableAssets = config.isAssetsEnabled();
        configData.defaultAssetId = config.getDefaultAssetId();
        configData.expenseKeywords = config.getExpenseKeywords();
        configData.incomeKeywords = config.getIncomeKeywords();
        configData.weekdayRate = config.getWeekdayOvertimeRate();
        configData.holidayRate = config.getHolidayOvertimeRate();
        configData.monthlyBaseSalary = config.getMonthlyBaseSalary();
        
        data.assistantConfig = configData;

        // 【新增】保存自动续费列表
        data.renewalList = config.getRenewalList();

        // 【周期记账】保存周期记账规则 & 【多账本 / AA】保存账本与 AA 数据
        AppDatabase db = AppDatabase.getDatabase(context);
        List<com.example.budgetapp.database.RecurringRule> recurringRules = db.recurringRuleDao().getAllRulesSync();
        data.recurringRules = recurringRules;
        data.bigItems = db.bigItemDao().getAllBigItemsSync();
        data.ledgers = db.ledgerDao().getAllLedgersSync();
        data.aaMembers = db.aaLedgerDao().getAllMembersGlobalSync();
        data.aaExpenses = db.aaLedgerDao().getAllExpensesGlobalSync();
        populateV9Data(db, data);

        // 【修复】携带原始数据类型保存 SharedPreferences
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        Map<String, BackupData.PrefItem> prefsMap = new HashMap<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (entry.getValue() != null) {
                String type = entry.getValue().getClass().getSimpleName();
                prefsMap.put(entry.getKey(), new BackupData.PrefItem(type, String.valueOf(entry.getValue())));
            }
        }
        data.appPreferences = prefsMap;

        String jsonString = gson.toJson(data);
        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri);
             ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            ZipEntry entry = new ZipEntry(JSON_FILE_NAME);
            zos.putNextEntry(entry);
            zos.write(jsonString.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

    }



    // ============================================================================================
    // 一木记账账单导入 (支持 xls/xlsx)
    // ============================================================================================
    public static BackupData importFromYimu(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取现有的分类结构
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 使用项目已有的 Apache POI 库读取 Excel
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0); // 默认读取第一个工作表
            boolean isDataSection = false;

            int timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1;

            SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            for (Row row : sheet) {
                if (row == null) continue;

                // 1. 寻找表头行，确定各列的索引
                if (!isDataSection) {
                    String firstCell = getCellText(row.getCell(0));
                    if ("日期".equals(firstCell) || firstCell.contains("日期")) {
                        isDataSection = true;
                        for (int i = 0; i < row.getLastCellNum(); i++) {
                            String header = getCellText(row.getCell(i)).trim();
                            if ("日期".equals(header)) timeIdx = i;
                            else if ("收支类型".equals(header)) typeIdx = i;
                            else if ("金额".equals(header)) amountIdx = i;
                            else if ("类别".equals(header)) catIdx = i;
                            else if ("二级分类".equals(header)) subCatIdx = i;
                            else if ("账户".equals(header)) accountIdx = i;
                            else if ("备注".equals(header)) remarkIdx = i;
                        }
                    }
                    continue; // 表头行处理完毕，跳过本次循环
                }

                // 2. 解析数据行
                if (timeIdx == -1 || typeIdx == -1 || amountIdx == -1) continue; // 关键列缺失

                String timeStr = getCellText(row.getCell(timeIdx)).trim();
                if (TextUtils.isEmpty(timeStr) || !timeStr.contains("-")) continue; // 无效时间直接跳过

                Transaction t = new Transaction();

                // === 解析时间 ===
                Date date = null;
                try {
                    date = sdf1.parse(timeStr);
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    try {
                        date = sdf2.parse(timeStr);
                        t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                    } catch (Exception e2) {
                        t.date = System.currentTimeMillis();
                    }
                }

                // 兜底：如果解析失败，使用当前时间
                if (date == null) {
                    date = new Date(t.date);
                }

                // === 备注与标识 ===
                // 将时间格式化为项目规范的 "MM-dd HH:mm"
                SimpleDateFormat noteDateFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                String noteTimePart = noteDateFmt.format(date);

                // 提取备注并拼装记录标识
                String remarkStr = (remarkIdx != -1) ? getCellText(row.getCell(remarkIdx)).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remarkStr)) {
                    t.note = noteTimePart;
                } else {
                    t.note = noteTimePart + " " + remarkStr;
                }

                // 收支类型
                String typeStr = (typeIdx != -1) ? getCellText(row.getCell(typeIdx)).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else {
                    t.type = 0; // "支出" 默认当作 0
                }

                // 金额 (一木支出的金额可能带有负号，取绝对值)
                String amountStr = getCellText(row.getCell(amountIdx)).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 类别处理
                String category = (catIdx != -1) ? getCellText(row.getCell(catIdx)).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row.getCell(subCatIdx)).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户处理
                String accountName = (accountIdx != -1) ? getCellText(row.getCell(accountIdx)).trim() : "";
                if (TextUtils.isEmpty(accountName)) {
                    accountName = "默认账户";
                }

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    // ============================================================================================
    // Verifin 账单导入 (支持直接导入 JSON 或 ZIP 压缩包)
    // ============================================================================================
    public static BackupData importFromVerifin(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        StringBuilder sb = new StringBuilder();
        boolean foundInZip = false;

        // 1. 首先尝试作为 ZIP 压缩包来读取
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // 寻找压缩包内的 backup.json 或任何 .json 文件
                if (entry.getName().endsWith(".json")) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    foundInZip = true;
                    break;
                }
            }
        } catch (Exception e) {
            // 解析 ZIP 失败，可能是个普通的文本文件，忽略此异常
        }

        // 2. 如果不是压缩包，或者压缩包里没找到 JSON，就作为普通文本直接读取
        if (!foundInZip) {
            sb.setLength(0); // 清空
            try (InputStream is = context.getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
        }

        if (sb.length() == 0) {
            throw new Exception("无法读取文件内容，或压缩包中未找到 JSON 数据");
        }

        org.json.JSONObject root = new org.json.JSONObject(sb.toString());
        if (!root.has("data")) {
            throw new Exception("无效的 Verifin 备份文件: 找不到 data 节点");
        }
        org.json.JSONObject dataObj = root.getJSONObject("data");

        // 1. 缓存分类字典 (categoryId -> categoryName)
        Map<String, String> categoryMap = new HashMap<>();
        if (dataObj.has("categories")) {
            org.json.JSONArray catsArr = dataObj.getJSONArray("categories");
            for (int i = 0; i < catsArr.length(); i++) {
                org.json.JSONObject catObj = catsArr.getJSONObject(i);
                categoryMap.put(catObj.getString("id"), catObj.getString("label"));
            }
        }

        // 2. 缓存账户字典 (accountId -> accountName)
        Map<String, String> accountMap = new HashMap<>();
        if (dataObj.has("accounts")) {
            org.json.JSONArray accsArr = dataObj.getJSONArray("accounts");
            for (int i = 0; i < accsArr.length(); i++) {
                org.json.JSONObject accObj = accsArr.getJSONObject(i);
                accountMap.put(accObj.getString("id"), accObj.getString("name"));
            }
        }

        // 3. 解析交易记录 (Entries)
        if (dataObj.has("entries")) {
            org.json.JSONArray entriesArr = dataObj.getJSONArray("entries");
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            for (int i = 0; i < entriesArr.length(); i++) {
                org.json.JSONObject entry = entriesArr.getJSONObject(i);
                Transaction t = new Transaction();

                // 解析类型 (expense -> 0, income -> 1, transfer -> 2)
                String typeStr = entry.optString("type", "expense");
                if ("income".equals(typeStr)) {
                    t.type = 1;
                } else if ("transfer".equals(typeStr)) {
                    t.type = 2; // 布卡记账 使用 2 代表互转
                } else {
                    t.type = 0;
                }

                // 解析金额
                t.amount = Math.abs(entry.optDouble("amount", 0.0));

                // 解析日期时间，兼容带有毫秒的情况 ("2026-09-29T17:09:22.849")
                String dateStr = entry.optString("occurredAt", "");
                if (dateStr.contains(".")) {
                    dateStr = dateStr.substring(0, dateStr.indexOf('.'));
                }
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // --- 核心：匹配账户与分类 ---
                String accId = entry.optString("accountId", "");
                String accountName = accountMap.containsKey(accId) ? accountMap.get(accId) : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                t.remark = ""; // 贯彻策略：原生备注留空

                if (t.type == 2) {
                    // 如果是资产互转，布卡记账的规则是 "类别为资产互转，note为 A账户 -> B账户"
                    t.category = "资产互转";
                    t.subCategory = "";
                    String toAccId = entry.optString("toAccountId", "");
                    String toAccountName = accountMap.containsKey(toAccId) ? accountMap.get(toAccId) : "未知账户";
                    t.note = accountName + " -> " + toAccountName;
                } else {
                    // 常规支出或收入
                    String catId = entry.optString("categoryId", "");
                    String categoryName = categoryMap.containsKey(catId) ? categoryMap.get(catId) : "其它";
                    t.category = categoryName;
                    t.subCategory = ""; // Verifin结构没有子分类

                    // 动态创建分类
                    if (t.type == 1 && !incCats.contains(categoryName)) incCats.add(categoryName);
                    else if (t.type == 0 && !expCats.contains(categoryName)) expCats.add(categoryName);

                    // 清洗 Verifin 备注：将原本的 "09-29 17:09 芝士奶盖..." 前面的时间剥离
                    String rawNote = entry.optString("note", "");
                    String parsedRemark = rawNote.replaceAll("^\\d{2}-\\d{2} \\d{2}:\\d{2}\\s*", "").trim();

                    // 记录标识拼装策略：没备注不加 auto
                    if (TextUtils.isEmpty(parsedRemark)) {
                        t.note = noteSdf.format(dateObj);
                    } else {
                        t.note = noteSdf.format(dateObj) + " " + parsedRemark;
                    }
                }

                transactions.add(t);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        return result;
    }

    // ============================================================================================
    // 小米钱包账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromXiaomi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssets = new ArrayList<>(); // 小米账单通常不带账户名，默认归入“默认账户”

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);
            boolean isDataSection = false;

            // 小米时间格式示例: 2026-04-23 08:34:15
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, catIdx = -1, subCatIdx = -1, typeIdx = -1, remarkIdx = -1, amtIdx = -1;

            for (Row row : sheet) {
                if (row == null) continue;

                // 1. 识别表头
                if (!isDataSection) {
                    String firstCell = getCellText(row.getCell(0));
                    if (firstCell.contains("账单日期") || firstCell.contains("记账分类")) {
                        isDataSection = true;
                        for (int i = 0; i < row.getLastCellNum(); i++) {
                            String h = getCellText(row.getCell(i)).trim();
                            if ("账单日期".equals(h)) dateIdx = i;
                            else if ("记账分类".equals(h)) catIdx = i;
                            else if ("分类子类".equals(h)) subCatIdx = i;
                            else if ("收支类型".equals(h)) typeIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                            else if ("金额".equals(h)) amtIdx = i;
                        }
                    }
                    continue;
                }

                // 2. 解析数据行
                if (dateIdx == -1 || typeIdx == -1 || amtIdx == -1) continue;

                String dateStr = getCellText(row.getCell(dateIdx)).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                Transaction t = new Transaction();

                // 时间与记录标识
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? getCellText(row.getCell(remarkIdx)).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 类型与金额
                String typeStr = getCellText(row.getCell(typeIdx)).trim();
                t.type = "收入".equals(typeStr) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(getCellText(row.getCell(amtIdx))));

                // 分类与二级分类
                String category = getCellText(row.getCell(catIdx)).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row.getCell(subCatIdx)).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户映射（小米账单通常不指定，默认设为 ID 1 或 匹配“默认账户”）
                t.assetId = matchAssetId("默认账户", allAssets);
                if (t.assetId == 0 && allAssets != null && !allAssets.isEmpty()) {
                    t.assetId = allAssets.get(0).id;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssets);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }
    // ============================================================================================
    // 通用表格账单导入（列头关键词识别，复用 util/autotrack/TableBillParser）
    //
    // 适用：表头含中英文常见字段名（日期/时间/收支类型/金额/类别/二级分类/账户/备注/商户/币种等）的 CSV。
    // 列头关键词逐字取自 apk_analysis/work/base3_report.md R8–R20。
    // 金额列与时间列为「结构定位」（附件3 R6/R7 未给表头关键词），此处按列名常见写法兜底识别，
    // 识别不到时按位置启发式（第一个能解析为金额的列 / 第一个能解析为时间的列）回退。
    // ============================================================================================
    public static BackupData importFromGenericCsv(Context context, Uri uri,
                                                  List<AssetAccount> allAssets) throws Exception {
        BackupData data = parseGenericCsvWithEncoding(context, uri, "UTF-8", allAssets);
        if (data.records == null || data.records.isEmpty()) {
            data = parseGenericCsvWithEncoding(context, uri, "GBK", allAssets);
        }
        return data;
    }

    private static BackupData parseGenericCsvWithEncoding(Context context, Uri uri,
                                                          String charsetName,
                                                          List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            List<String> header = null;
            com.example.budgetapp.util.autotrack.TableBillParser.ColumnIndex idx = null;
            int amountCol = -1;
            int timeCol = -1;
            String line;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                List<String> tokens = parseCsvLine(line);

                if (header == null) {
                    // 第一行视为表头
                    header = tokens;
                    idx = com.example.budgetapp.util.autotrack.TableBillParser
                            .detectColumns(header);
                    // 金额/时间列：先按常见列名兜底识别，识别不到留 -1
                    amountCol = findColumnByNames(header,
                            "金额", "amount", "money", "交易金额", "账目金额", "发生额");
                    timeCol = findColumnByNames(header,
                            "日期", "时间", "date", "time", "交易时间", "交易日期", "记账日期");
                    continue;
                }

                if (tokens.isEmpty()) continue;

                // 金额列与时间列都识别不到则无法导入
                if (amountCol < 0 && timeCol < 0) continue;

                double amount = -1d;
                if (amountCol >= 0 && amountCol < tokens.size()) {
                    amount = com.example.budgetapp.util.autotrack.AmountRules
                            .parseAmount(tokens.get(amountCol));
                }
                if (amount <= 0) continue;

                Transaction t = new Transaction();
                t.amount = Math.abs(amount);

                // 时间
                long timeMs = -1L;
                if (timeCol >= 0 && timeCol < tokens.size()) {
                    timeMs = com.example.budgetapp.util.autotrack.TimeRules
                            .parseTime(tokens.get(timeCol));
                }
                t.date = timeMs > 0 ? timeMs : System.currentTimeMillis();

                // 收支方向：类型列关键词（附件3 R21），缺失时按金额符号兜底（附件3 R22）
                t.type = resolveRowType(tokens, idx, amount);

                // 分类（附件3 R12/R13/R14）
                String parent = safeCell(tokens, idx != null ? idx.parentCategory : -1);
                String cat = safeCell(tokens, idx != null ? idx.category : -1);
                String sub = safeCell(tokens, idx != null ? idx.subCategory : -1);
                if (TextUtils.isEmpty(cat)) cat = parent;
                if (TextUtils.isEmpty(cat)) cat = "其它";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(cat)) targetList.add(cat);
                t.category = cat;

                if (!TextUtils.isEmpty(sub)) {
                    List<String> subs = subCatMap.get(cat);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, cat));
                        subCatMap.put(cat, subs);
                    }
                    if (!subs.contains(sub)) subs.add(sub);
                    t.subCategory = sub;
                } else {
                    t.subCategory = "";
                }

                // 备注与商户（附件3 R15/R17）
                String note = safeCell(tokens, idx != null ? idx.note : -1);
                String merchant = safeCell(tokens, idx != null ? idx.merchant : -1);
                t.remark = "";
                if (!TextUtils.isEmpty(merchant) && !TextUtils.isEmpty(note)) {
                    t.note = merchant + " " + note;
                } else if (!TextUtils.isEmpty(merchant)) {
                    t.note = merchant;
                } else {
                    t.note = note;
                }

                // 账户（附件3 R9），含动态新增
                String accountName = safeCell(tokens, idx != null ? idx.account : -1);
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    Integer cached = newAssetMap.get(accountName);
                    if (cached != null) {
                        t.assetId = cached;
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        return result;
    }

    /** 按候选列名查找列下标，先精确后包含。 */
    private static int findColumnByNames(List<String> header, String... names) {
        if (header == null) return -1;
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) continue;
            String cell = h.replace("\ufeff", "").trim();
            for (String n : names) {
                if (cell.equalsIgnoreCase(n)) return i;
            }
        }
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) continue;
            String cell = h.replace("\ufeff", "").trim().toLowerCase(Locale.ROOT);
            for (String n : names) {
                if (cell.contains(n.toLowerCase(Locale.ROOT))) return i;
            }
        }
        return -1;
    }

    /** 安全取单元格。 */
    private static String safeCell(List<String> tokens, int index) {
        if (index < 0 || index >= tokens.size()) return "";
        String v = tokens.get(index);
        return v == null ? "" : v.trim();
    }

    /** 行类型判定：类型列关键词优先，金额符号兜底。出处：附件3 R21/R22。 */
    private static int resolveRowType(List<String> tokens,
                                      com.example.budgetapp.util.autotrack.TableBillParser.ColumnIndex idx,
                                      double amount) {
        String typeCell = safeCell(tokens, idx != null ? idx.type : -1);
        if (!TextUtils.isEmpty(typeCell)) {
            String s = typeCell.trim();
            if (s.equalsIgnoreCase("支出") || s.equalsIgnoreCase("支出退款")
                    || s.equalsIgnoreCase("expense")) return 0;
            if (s.equalsIgnoreCase("收入") || s.equalsIgnoreCase("收入退款")
                    || s.equalsIgnoreCase("income")) return 1;
            if (s.equalsIgnoreCase("转账") || s.equalsIgnoreCase("余额变更")
                    || s.equalsIgnoreCase("余额调整") || s.equalsIgnoreCase("转入")
                    || s.equalsIgnoreCase("transfer in") || s.equalsIgnoreCase("转出")
                    || s.equalsIgnoreCase("transfer out")) return 2;
        }
        // 金额符号兜底
        String raw = safeCell(tokens, idx != null ? idx.type : -1);
        if (raw.startsWith("-")) return 1;
        return 0;
    }

    // ============================================================================================
    // 飞鸭记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromFeiya(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：GBK 编码
        BackupData data = parseFeiyaCsvWithEncoding(context, uri, "GBK", allAssets);
        // 如果解析为空，第二次尝试：UTF-8 编码
        if (data.records == null || data.records.isEmpty()) {
            data = parseFeiyaCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseFeiyaCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 飞鸭的时间格式可能是 "2026-04-20" 也可能是带时间的格式，做多重兼容
            SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int timeIdx = -1, typeIdx = -1, catIdx = -1, subCatIdx = -1, amtIdx = -1, accIdx = -1, remarkIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("时间") && line.contains("类型") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("时间".equals(h)) timeIdx = i;
                        else if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("账户".equals(h)) accIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                if (tokens.size() <= Math.max(timeIdx, amtIdx)) continue; // 关键列缺失则跳过

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1 && typeIdx < tokens.size()) ? tokens.get(typeIdx).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0; // 不是收入默认算作支出 (0)

                // 2. 金额映射 (取绝对值)
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 3. 时间与记录标识映射
                String dateStr = tokens.get(timeIdx).trim();
                Date dateObj = null;
                try { dateObj = parserSdf1.parse(dateStr); } catch (Exception ignored) {}
                if (dateObj == null) {
                    try { dateObj = parserSdf2.parse(dateStr); } catch (Exception ignored) {}
                }
                if (dateObj == null) dateObj = new Date(); // 解析失败兜底为当前时间

                t.date = dateObj.getTime();

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 4. 分类映射 (含动态新增)
                String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射 (含动态新增)
                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户"; // 飞鸭中可能为空

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        return result;
    }

    // ============================================================================================
    // 咔皮记账账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromKapi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);
            boolean isDataSection = false;

            // 咔皮记账的日期和时间可能是分开的，需要合并解析
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1;

            for (Row row : sheet) {
                if (row == null) continue;

                if (!isDataSection) {
                    String firstCell = getCellText(row.getCell(0));
                    if (firstCell.contains("日期") || firstCell.contains("收支")) {
                        isDataSection = true;
                        for (int i = 0; i < row.getLastCellNum(); i++) {
                            String h = getCellText(row.getCell(i)).trim();
                            if ("日期".equals(h)) dateIdx = i;
                            else if ("时间".equals(h)) timeIdx = i;
                            else if ("类型".equals(h) || "收支类型".equals(h)) typeIdx = i;
                            else if ("金额".equals(h)) amountIdx = i;
                            else if ("一级分类".equals(h) || "分类".equals(h)) catIdx = i;
                            else if ("二级分类".equals(h) || "子分类".equals(h)) subCatIdx = i;
                            else if ("账户".equals(h)) accountIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                        }
                    }
                    continue;
                }

                // 核心必填列
                if (dateIdx == -1 || amountIdx == -1) continue;

                String dateStr = getCellText(row.getCell(dateIdx)).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                String timeStr = (timeIdx != -1) ? getCellText(row.getCell(timeIdx)).trim() : "00:00:00";

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1) ? getCellText(row.getCell(typeIdx)).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0;

                // 2. 金额映射
                t.amount = Math.abs(parseDoubleSafe(getCellText(row.getCell(amountIdx))));

                // 3. 时间与记录标识映射
                // 兼容带斜杠或带横杠的日期格式
                String cleanDateStr = dateStr.replace("/", "-");
                String combinedDateTime = cleanDateStr + " " + timeStr;

                Date dateObj = null;
                SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

                try {
                    // 先尝试带秒的格式
                    dateObj = parserSdf1.parse(combinedDateTime);
                } catch (Exception e) {
                    try {
                        // 如果失败，尝试不带秒的格式
                        dateObj = parserSdf2.parse(combinedDateTime);
                    } catch (Exception e2) {
                        // ignore
                    }
                }

                // 如果解析成功使用真实时间，失败则作为兜底使用当前时间
                if (dateObj != null) {
                    t.date = dateObj.getTime();
                } else {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? getCellText(row.getCell(remarkIdx)).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }

                // 4. 分类映射
                String category = (catIdx != -1) ? getCellText(row.getCell(catIdx)).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row.getCell(subCatIdx)).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射
                String accountName = (accountIdx != -1) ? getCellText(row.getCell(accountIdx)).trim() : "默认账户";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户";

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    // ============================================================================================
    // 小青账账单导入 (支持 CSV)
    // ============================================================================================
    // 1. 公开的入口方法：负责双重编码尝试
    public static BackupData importFromXiaoqing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：使用 GBK (ANSI) 编码解析
        BackupData data = parseXiaoqingCsvWithEncoding(context, uri, "GBK", allAssets);

        // 如果解析出来的记录为空，说明编码可能不对，第二次尝试：使用 UTF-8
        if (data.records == null || data.records.isEmpty()) {
            data = parseXiaoqingCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    // 2. 私有的核心解析方法：注意这里的参数列表必须包含 String charsetName
    private static BackupData parseXiaoqingCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取分类配置
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 注意：这里的 charsetName 来源于方法参数
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 小青账日期格式: 2026-4-17 16:57
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-M-d H:m", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, amtIdx = -1, catIdx = -1, subCatIdx = -1, dateIdx = -1, remarkIdx = -1, accIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("收支类型") && line.contains("记账日期")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("收支类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("子分类".equals(h)) subCatIdx = i;
                        else if ("记账日期".equals(h)) dateIdx = i;
                        else if ("备注信息".equals(h)) remarkIdx = i;
                        else if ("账户名称".equals(h)) accIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                // 确保索引有效
                if (tokens.size() <= Math.max(dateIdx, amtIdx)) continue;

                Transaction t = new Transaction();

                // 类型与金额
                t.type = "收入".equals(tokens.get(typeIdx).trim()) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 时间与标识
                String dateStr = tokens.get(dateIdx).trim();
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 分类与账户逻辑
                String category = tokens.get(catIdx).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category; t.subCategory = subCategory;

                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) { t.assetId = newAssetMap.get(accountName); }
                    else {
                        maxAssetId++; AssetAccount na = new AssetAccount(accountName, 0.0, 0);
                        na.id = maxAssetId; newAssetsToCreate.add(na);
                        newAssetMap.put(accountName, maxAssetId); t.assetId = maxAssetId;
                    }
                } else { t.assetId = matchedId; }
                transactions.add(t);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        return result;
    }

    // ============================================================================================
    // 蜜蜂记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromBeeCount(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 先尝试 GBK 解析，失败或为空再尝试 UTF-8 编码
        BackupData data = parseBeeCountCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseBeeCountCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseBeeCountCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            // 【新增】用于格式化记录标识的时间部分
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1, accountIdx = -1, remarkIdx = -1, timeIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1); // 过滤 BOM
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头行，蜜蜂记账一般包含这些关键字段
                if (!isDataSection && line.contains("类型") && line.contains("分类") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amountIdx = i;
                        else if ("账户".equals(h)) accountIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("时间".equals(h)) timeIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(typeIdx, catIdx), Math.max(amountIdx, timeIdx));

                // 列不足直接跳过
                if (typeIdx == -1 || catIdx == -1 || amountIdx == -1 || timeIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = tokens.get(typeIdx).trim();
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0; // 默认或者其他状态当作支出处理
                }

                // 2. 金额映射
                String amountStr = tokens.get(amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 3. 时间与记录标识、备注的统一映射
                String timeStr = tokens.get(timeIdx).trim();
                Date dateObj = null;
                try {
                    dateObj = sdf.parse(timeStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    t.date = System.currentTimeMillis();
                    dateObj = new Date(t.date); // 兜底使用当前时间
                }

                // 提取原账单备注用于拼装记录标识
                String parsedRemark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";

                // 原生备注字段直接留空，保持界面清爽
                t.remark = "";

                // 将提取出的备注拼接到记录标识 (note) 的时间后面
                if (TextUtils.isEmpty(parsedRemark)) {
                    t.note = noteSdf.format(dateObj); // 没有备注，仅保留时间 "MM-dd HH:mm"
                } else {
                    t.note = noteSdf.format(dateObj) + " " + parsedRemark; // 有备注，拼接空格
                }

                // 5. 分类和二级分类映射 (不存在则自动生成)
                String category = tokens.get(catIdx).trim();
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                if (TextUtils.isEmpty(category)) category = "其它";

                // 分类判断并新增
                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                // 二级分类判断并新增
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }

                t.category = category;
                t.subCategory = subCategory;

                // 6. 账户映射 (如果不匹配则新建)
                String accountName = (accountIdx != -1 && accountIdx < tokens.size()) ? tokens.get(accountIdx).trim() : "";
                int matchedId = matchAssetId(accountName, allAssets);

                if (matchedId == 0 && !TextUtils.isEmpty(accountName) && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0); // 默认为普通资产类型
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap; // 返回带新增子分类的列表
        return data;
    }

    // ============================================================================================
    // 小星记账账单导入 (同时支持 Excel .xlsx/.xls 多 Sheet 导出与 CSV 模板)
    // ============================================================================================
    public static BackupData importFromXiaoXing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        byte[] header = new byte[4];
        int readLen = 0;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                readLen = is.read(header);
            }
        }

        boolean isZipXlsx = readLen >= 2 && header[0] == 0x50 && header[1] == 0x4B;
        boolean isOleXls = readLen >= 4 && (header[0] & 0xFF) == 0xD0 && (header[1] & 0xFF) == 0xCF
                && (header[2] & 0xFF) == 0x11 && (header[3] & 0xFF) == 0xE0;

        if (isZipXlsx || isOleXls) {
            return parseXiaoXingExcel(context, uri, allAssets);
        }

        BackupData data = parseXiaoXingCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseXiaoXingCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseXiaoXingExcel(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = buildExistingSubCatMap(context, expCats, incCats);

        int[] maxAssetIdHolder = new int[]{getMaxAssetId(allAssets)};

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet expenseSheet = workbook.getSheet("支出");
            if (expenseSheet != null) {
                parseXiaoXingExcelSheet(context, expenseSheet, 0, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, expCats, incCats, subCatMap, transactions);
            }

            Sheet incomeSheet = workbook.getSheet("收入");
            if (incomeSheet != null) {
                parseXiaoXingExcelSheet(context, incomeSheet, 1, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, expCats, incCats, subCatMap, transactions);
            }

            Sheet transferSheet = workbook.getSheet("转账");
            if (transferSheet != null) {
                parseXiaoXingExcelTransferSheet(transferSheet, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, transactions);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    private static void parseXiaoXingExcelSheet(
            Context context,
            Sheet sheet,
            int txType,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder,
            List<String> expCats,
            List<String> incCats,
            Map<String, List<String>> subCatMap,
            List<Transaction> transactions) {

        int dateIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1, accountIdx = -1;
        int currencyIdx = -1, merchantIdx = -1, budgetIdx = -1, remarkIdx = -1;
        boolean headerFound = false;
        SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

        for (Row row : sheet) {
            if (row == null) continue;
            if (!headerFound) {
                for (int i = 0; i < row.getLastCellNum(); i++) {
                    String h = getCellText(row.getCell(i)).trim();
                    if ("支出日期".equals(h) || "收入日期".equals(h) || "日期".equals(h)) dateIdx = i;
                    else if ("支出大类".equals(h) || "收入大类".equals(h) || "大类".equals(h)) catIdx = i;
                    else if ("支出小类".equals(h) || "收入小类".equals(h) || "小类".equals(h)) subCatIdx = i;
                    else if ("支出金额".equals(h) || "收入金额".equals(h) || "金额".equals(h)) amountIdx = i;
                    else if ("支出账户".equals(h) || "收入账户".equals(h) || "账户".equals(h)) accountIdx = i;
                    else if ("币种".equals(h)) currencyIdx = i;
                    else if ("商家".equals(h)) merchantIdx = i;
                    else if ("预算统计设置".equals(h)) budgetIdx = i;
                    else if ("备注".equals(h)) remarkIdx = i;
                }
                if (dateIdx != -1 && amountIdx != -1) {
                    headerFound = true;
                }
                continue;
            }

            String dateStr = getCellText(row.getCell(dateIdx)).trim();
            String amountStr = getCellText(row.getCell(amountIdx)).trim();
            if (TextUtils.isEmpty(dateStr) || TextUtils.isEmpty(amountStr)) continue;

            double amount = Math.abs(parseDoubleSafe(amountStr));
            if (amount <= 0) continue;

            Transaction t = new Transaction();
            t.type = txType;
            t.amount = amount;

            Date dateObj = parseFlexibleDate(dateStr);
            t.date = dateObj.getTime();

            String remark = (remarkIdx != -1) ? getCellText(row.getCell(remarkIdx)).trim() : "";
            String merchant = (merchantIdx != -1) ? getCellText(row.getCell(merchantIdx)).trim() : "";
            if (TextUtils.isEmpty(remark) && !TextUtils.isEmpty(merchant)) {
                remark = merchant;
            }
            t.remark = "";
            t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

            String category = (catIdx != -1) ? getCellText(row.getCell(catIdx)).trim() : "";
            String subCategory = (subCatIdx != -1) ? getCellText(row.getCell(subCatIdx)).trim() : "";
            if (TextUtils.isEmpty(category) && !TextUtils.isEmpty(subCategory)) {
                category = subCategory;
                subCategory = "";
            }
            if (TextUtils.isEmpty(category)) category = "其它";

            List<String> targetList = (txType == 1) ? incCats : expCats;
            if (!targetList.contains(category)) targetList.add(category);
            if (!TextUtils.isEmpty(subCategory)) {
                List<String> subs = subCatMap.get(category);
                if (subs == null) {
                    subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                    subCatMap.put(category, subs);
                }
                if (!subs.contains(subCategory)) subs.add(subCategory);
            }
            t.category = category;
            t.subCategory = subCategory;

            String accountName = (accountIdx != -1) ? getCellText(row.getCell(accountIdx)).trim() : "";
            t.assetId = resolveOrCreateAssetId(accountName, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);

            String currencyName = (currencyIdx != -1) ? getCellText(row.getCell(currencyIdx)).trim() : "";
            t.currencySymbol = mapXiaoXingCurrency(currencyName);

            if (budgetIdx != -1) {
                String budgetSetting = getCellText(row.getCell(budgetIdx)).trim();
                t.excludeFromBudget = "不计入预算".equals(budgetSetting);
            }

            transactions.add(t);
        }
    }

    private static void parseXiaoXingExcelTransferSheet(
            Sheet sheet,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder,
            List<Transaction> transactions) {

        int dateIdx = -1, subCatIdx = -1, amountIdx = -1, currencyIdx = -1;
        int fromAccIdx = -1, toAccIdx = -1, remarkIdx = -1;
        boolean headerFound = false;

        for (Row row : sheet) {
            if (row == null) continue;
            if (!headerFound) {
                for (int i = 0; i < row.getLastCellNum(); i++) {
                    String h = getCellText(row.getCell(i)).trim();
                    if ("转账日期".equals(h) || "日期".equals(h)) dateIdx = i;
                    else if ("转账类别".equals(h)) subCatIdx = i;
                    else if ("金额".equals(h)) amountIdx = i;
                    else if ("币种".equals(h)) currencyIdx = i;
                    else if ("转出账户".equals(h)) fromAccIdx = i;
                    else if ("转入账户".equals(h)) toAccIdx = i;
                    else if ("备注".equals(h)) remarkIdx = i;
                }
                if (dateIdx != -1 && amountIdx != -1) {
                    headerFound = true;
                }
                continue;
            }

            String dateStr = getCellText(row.getCell(dateIdx)).trim();
            String amountStr = getCellText(row.getCell(amountIdx)).trim();
            if (TextUtils.isEmpty(dateStr) || TextUtils.isEmpty(amountStr)) continue;

            double amount = Math.abs(parseDoubleSafe(amountStr));
            if (amount <= 0) continue;

            Transaction t = new Transaction();
            t.type = 2;
            t.amount = amount;
            t.date = parseFlexibleDate(dateStr).getTime();
            t.category = "资产互转";
            t.subCategory = (subCatIdx != -1) ? getCellText(row.getCell(subCatIdx)).trim() : "";
            t.remark = "";

            String fromAcc = (fromAccIdx != -1) ? getCellText(row.getCell(fromAccIdx)).trim() : "默认账户";
            String toAcc = (toAccIdx != -1) ? getCellText(row.getCell(toAccIdx)).trim() : "未知账户";
            if (TextUtils.isEmpty(fromAcc)) fromAcc = "默认账户";
            if (TextUtils.isEmpty(toAcc)) toAcc = "未知账户";

            t.assetId = resolveOrCreateAssetId(fromAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
            if (!"未知账户".equals(toAcc)) {
                resolveOrCreateAssetId(toAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
            }

            String remark = (remarkIdx != -1) ? getCellText(row.getCell(remarkIdx)).trim() : "";
            t.note = TextUtils.isEmpty(remark) ? (fromAcc + " -> " + toAcc) : (fromAcc + " -> " + toAcc + " (" + remark + ")");

            String currencyName = (currencyIdx != -1) ? getCellText(row.getCell(currencyIdx)).trim() : "";
            t.currencySymbol = mapXiaoXingCurrency(currencyName);

            transactions.add(t);
        }
    }

    private static BackupData parseXiaoXingCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = buildExistingSubCatMap(context, expCats, incCats);

        int[] maxAssetIdHolder = new int[]{getMaxAssetId(allAssets)};

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, dateIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1;
            int acc1Idx = -1, acc2Idx = -1, remarkIdx = -1, currencyIdx = -1, merchantIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (!isDataSection && line.contains("类型") && line.contains("日期") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("类型".equals(h)) typeIdx = i;
                        else if ("日期".equals(h)) dateIdx = i;
                        else if ("大类".equals(h)) catIdx = i;
                        else if ("小类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amountIdx = i;
                        else if ("账户".equals(h)) acc1Idx = i;
                        else if ("账户2".equals(h)) acc2Idx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("币种".equals(h)) currencyIdx = i;
                        else if ("商家".equals(h)) merchantIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(typeIdx, dateIdx), amountIdx);
                if (typeIdx == -1 || dateIdx == -1 || amountIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                String typeStr = tokens.get(typeIdx).trim();
                if (!"支出".equals(typeStr) && !"收入".equals(typeStr) && !"转账".equals(typeStr)) {
                    continue;
                }

                double amount = Math.abs(parseDoubleSafe(tokens.get(amountIdx)));
                if (amount <= 0) continue;

                Date dateObj = parseFlexibleDate(tokens.get(dateIdx).trim());
                Transaction t = new Transaction();
                t.date = dateObj.getTime();
                t.amount = amount;
                t.remark = "";

                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                String merchant = (merchantIdx != -1 && merchantIdx < tokens.size()) ? tokens.get(merchantIdx).trim() : "";
                if ("/".equals(remark)) remark = "";
                if ("/".equals(merchant)) merchant = "";
                if (TextUtils.isEmpty(remark) && !TextUtils.isEmpty(merchant)) {
                    remark = merchant;
                }

                String acc1 = (acc1Idx != -1 && acc1Idx < tokens.size()) ? tokens.get(acc1Idx).trim() : "";
                String acc2 = (acc2Idx != -1 && acc2Idx < tokens.size()) ? tokens.get(acc2Idx).trim() : "";
                if ("/".equals(acc1)) acc1 = "";
                if ("/".equals(acc2)) acc2 = "";

                if ("转账".equals(typeStr)) {
                    t.type = 2;
                    t.category = "资产互转";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";
                    t.subCategory = "/".equals(subCategory) ? "" : subCategory;
                    String fromAcc = TextUtils.isEmpty(acc1) ? "默认账户" : acc1;
                    String toAcc = TextUtils.isEmpty(acc2) ? "未知账户" : acc2;
                    t.assetId = resolveOrCreateAssetId(fromAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                    if (!"未知账户".equals(toAcc)) {
                        resolveOrCreateAssetId(toAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                    }
                    t.note = TextUtils.isEmpty(remark) ? (fromAcc + " -> " + toAcc) : (fromAcc + " -> " + toAcc + " (" + remark + ")");
                } else {
                    t.type = "收入".equals(typeStr) ? 1 : 0;
                    t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

                    String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";
                    if ("/".equals(category)) category = "";
                    if ("/".equals(subCategory)) subCategory = "";

                    if (TextUtils.isEmpty(category) && !TextUtils.isEmpty(subCategory)) {
                        category = subCategory;
                        subCategory = "";
                    }
                    if (TextUtils.isEmpty(category)) category = "其它";

                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                    t.category = category;
                    t.subCategory = subCategory;
                    t.assetId = resolveOrCreateAssetId(acc1, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                }

                String currencyName = (currencyIdx != -1 && currencyIdx < tokens.size()) ? tokens.get(currencyIdx).trim() : "";
                t.currencySymbol = mapXiaoXingCurrency(currencyName);
                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    private static Map<String, List<String>> buildExistingSubCatMap(Context context, List<String> expCats, List<String> incCats) {
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, new ArrayList<>(subs));
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, new ArrayList<>(subs));
        }
        return subCatMap;
    }

    private static int getMaxAssetId(List<AssetAccount> allAssets) {
        int maxId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxId) maxId = a.id;
            }
        }
        return maxId;
    }

    private static int resolveOrCreateAssetId(
            String accountName,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder) {

        if (TextUtils.isEmpty(accountName) || "/".equals(accountName) || "无账户".equals(accountName)) {
            return 0;
        }
        int matchedId = matchAssetId(accountName, allAssets);
        if (matchedId != 0) {
            return matchedId;
        }
        Integer existingNewId = newAssetMap.get(accountName);
        if (existingNewId != null) {
            return existingNewId;
        }
        maxAssetIdHolder[0]++;
        int newId = maxAssetIdHolder[0];
        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
        newAsset.id = newId;
        newAssetsToCreate.add(newAsset);
        newAssetMap.put(accountName, newId);
        return newId;
    }

    private static Date parseFlexibleDate(String rawDate) {
        if (TextUtils.isEmpty(rawDate)) return new Date();
        String normalized = rawDate.trim().replace("/", "-");
        String[] patterns = new String[]{
                "yyyy-M-d H:m:s",
                "yyyy-M-d H:m",
                "yyyy-M-d"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.getDefault());
                Date d = sdf.parse(normalized);
                if (d != null) return d;
            } catch (Exception ignored) {
            }
        }
        return new Date();
    }

    private static String mapXiaoXingCurrency(String currencyName) {
        if (TextUtils.isEmpty(currencyName) || "人民币".equals(currencyName) || "/".equals(currencyName)) {
            return "¥";
        }
        if (currencyName.contains("美元")) return "$";
        if (currencyName.contains("欧元")) return "€";
        if (currencyName.contains("英镑")) return "£";
        if (currencyName.contains("港币") || currencyName.contains("港元")) return "HK$";
        if (currencyName.contains("台币")) return "NT$";
        if (currencyName.contains("日元")) return "JP¥";
        if (currencyName.contains("韩元")) return "₩";
        return "¥";
    }
    public static BackupData importFromZip(Context context, Uri uri) throws Exception {
         try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(inputStream)) {

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().equals(JSON_FILE_NAME)) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    Gson gson = new Gson();
                    BackupData data = gson.fromJson(sb.toString(), BackupData.class);

                    if (data.autoAssetRules != null && !data.autoAssetRules.isEmpty()) {
                         for (String ruleStr : data.autoAssetRules) {
                            AutoAssetManager.AssetRule rule = AutoAssetManager.AssetRule.fromString(ruleStr);
                            if (rule != null) {
                                AutoAssetManager.addRule(context, rule);
                            }
                        }
                    }

                    if (data.assistantConfig != null) {
                        restoreAssistantConfig(context, data.assistantConfig);
                    }

                    if (data.subCategoryMap != null) {
                        for (Map.Entry<String, List<String>> entryMap : data.subCategoryMap.entrySet()) {
                            CategoryManager.saveSubCategories(context, entryMap.getKey(), entryMap.getValue());
                        }
                    }

                    // 【新增】恢复自动续费列表
                    if (data.renewalList != null) {
                        new AssistantConfig(context).saveRenewalList(data.renewalList);
                    }

                    // 【周期记账】恢复周期记账规则
                    if (data.recurringRules != null && !data.recurringRules.isEmpty()) {
                        AppDatabase db = AppDatabase.getDatabase(context);
                        for (com.example.budgetapp.database.RecurringRule rule : data.recurringRules) {
                            rule.id = 0; // 重置ID让数据库自动分配
                            db.recurringRuleDao().insert(rule);
                        }
                    }
                    if (data.bigItems != null && !data.bigItems.isEmpty()) {
                        AppDatabase db = AppDatabase.getDatabase(context);
                        for (com.example.budgetapp.database.BigItem item : data.bigItems) {
                            item.id = 0;
                            db.bigItemDao().insert(item);
                        }
                    }

                    // 【多账本】恢复账本列表并兼容老版本备份（缺省 ledgerId 回落至默认账本 1）
                    restoreLedgersAndNormalizeRecords(context, data, false);

                    // 【修复】按照原数据类型恢复，防止类型转换异常崩溃
                    if (data.appPreferences != null) {
                        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
                        for (Map.Entry<String, BackupData.PrefItem> entryMap : data.appPreferences.entrySet()) {
                            String key = entryMap.getKey();
                            BackupData.PrefItem item = entryMap.getValue();
                            if (item == null || item.value == null) continue;
                            try {
                                switch (item.type) {
                                    case "Boolean": editor.putBoolean(key, Boolean.parseBoolean(item.value)); break;
                                    case "Integer": editor.putInt(key, Integer.parseInt(item.value)); break;
                                    case "Float": editor.putFloat(key, Float.parseFloat(item.value)); break;
                                    case "Long": editor.putLong(key, Long.parseLong(item.value)); break;
                                    default: editor.putString(key, item.value); break;
                                }
                            } catch (Exception e) {
                                Log.e("BackupManager", "恢复配置异常", e);
                            }
                        }
                        editor.apply();
                        com.example.budgetapp.util.LedgerManager.reloadFromPreferences(context);
                    }

                    return data;
                }
            }
        }
        throw new Exception("无法识别的备份文件：未找到数据文件 " + JSON_FILE_NAME);
    }

    // ============================================================================================
    // Excel (CSV) 导出/导入
    // ============================================================================================

    public static void exportToExcel(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();

        Map<Integer, String> assetMap = new HashMap<>();
        for (AssetAccount asset : assets) {
            assetMap.put(asset.id, asset.name);
        }

        StringBuilder csvBuilder = new StringBuilder();
        csvBuilder.append('\ufeff'); // BOM

        // 【修改】写入顺序：先写配置数据，最后写交易记录

        // -------------------------
        // 1. 资产列表 (原第2部分，现移至第1)
        // -------------------------
        csvBuilder.append("=== 资产账户列表 ===\n");
        // 【修改】加入 "计入总资产" 和 "图标"
        csvBuilder.append("ID,账户名称,余额,类型,币种,计入总资产,图标,资产分类\n");
        for (AssetAccount asset : assets) {
            csvBuilder.append(asset.id).append(",");
            csvBuilder.append(escapeCsv(asset.name)).append(",");
            csvBuilder.append(asset.amount).append(",");
            String assetTypeStr;
            switch (asset.type) {
                case 1: assetTypeStr = "负债"; break;
                case 2: assetTypeStr = "借出"; break;
                default: assetTypeStr = "资产"; break;
            }
            csvBuilder.append(assetTypeStr).append(",");
            String symbol = (asset.currencySymbol == null) ? "¥" : asset.currencySymbol;
            csvBuilder.append(escapeCsv(symbol)).append(",");
            csvBuilder.append(asset.isIncludedInTotal).append(",");
            csvBuilder.append(escapeCsv(asset.svgIcon == null ? "" : asset.svgIcon)).append(",");
            csvBuilder.append(escapeCsv(asset.assetCategory == null ? "" : asset.assetCategory)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 2. 分类预设
        // -------------------------
        csvBuilder.append("=== 分类预设配置 ===\n");
        csvBuilder.append("分类类型,分类名称\n");
        List<String> expenseCategories = CategoryManager.getExpenseCategories(context);
        for (String category : expenseCategories) {
            csvBuilder.append("支出,").append(escapeCsv(category)).append("\n");
        }
        List<String> incomeCategories = CategoryManager.getIncomeCategories(context);
        for (String category : incomeCategories) {
            csvBuilder.append("收入,").append(escapeCsv(category)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 3. 二级分类配置
        // -------------------------
        csvBuilder.append("=== 二级分类配置 ===\n");
        csvBuilder.append("一级分类,二级分类列表\n");
        List<String> allCats = new ArrayList<>(expenseCategories);
        allCats.addAll(incomeCategories);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                csvBuilder.append(escapeCsv(parent)).append(",")
                          .append(escapeCsv(TextUtils.join("|", subs))).append("\n");
            }
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 4. 记账助手配置
        // -------------------------
        csvBuilder.append("=== 记账助手配置 ===\n");
        csvBuilder.append("配置项,值\n");
        AssistantConfig config = new AssistantConfig(context);
        csvBuilder.append("自动记账开关,").append(config.isEnabled()).append("\n");
//        csvBuilder.append("退款监听,").append(config.isRefundEnabled()).append("\n");
        csvBuilder.append("资产模块,").append(config.isAssetsEnabled()).append("\n");
        csvBuilder.append("默认资产ID,").append(config.getDefaultAssetId()).append("\n");
        csvBuilder.append("工作日加班倍率,").append(config.getWeekdayOvertimeRate()).append("\n");
        csvBuilder.append("节假日加班倍率,").append(config.getHolidayOvertimeRate()).append("\n");
        csvBuilder.append("月薪底薪,").append(config.getMonthlyBaseSalary()).append("\n");
        csvBuilder.append("支出关键字,").append(escapeCsv(joinSet(config.getExpenseKeywords()))).append("\n");
        csvBuilder.append("收入关键字,").append(escapeCsv(joinSet(config.getIncomeKeywords()))).append("\n");
        csvBuilder.append("\n\n");

        // -------------------------
        // 5. 自动资产规则
        // -------------------------
        csvBuilder.append("=== 自动资产规则 ===\n");
        csvBuilder.append("应用包名,关键字,绑定资产ID\n");
        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        for (AutoAssetManager.AssetRule rule : rules) {
            csvBuilder.append(escapeCsv(rule.packageName)).append(",");
            csvBuilder.append(escapeCsv(rule.keyword)).append(",");
            csvBuilder.append(rule.assetId).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 6. 应用偏好设置 (找到这部分，加入类型列)
        // -------------------------
        csvBuilder.append("=== 应用偏好设置 ===\n");
        csvBuilder.append("键,类型,值\n"); // 【修复】增加"类型"列
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            Object val = entry.getValue();
            if (val == null) continue;
            String type = val.getClass().getSimpleName();
            csvBuilder.append(escapeCsv(entry.getKey())).append(",")
                    .append(escapeCsv(type)).append(",")
                    .append(escapeCsv(String.valueOf(val))).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 7. 自动续费设置【新增】
        // -------------------------
        csvBuilder.append("=== 自动续费设置 ===\n");
        csvBuilder.append("JSON数据\n");
        List<RenewalItem> renewals = new AssistantConfig(context).getRenewalList();
        for (RenewalItem item : renewals) {
            csvBuilder.append(escapeCsv(item.toJson())).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 8. 交易记录
        // -------------------------
        csvBuilder.append("=== 交易记录 ===\n");
        // 【修改】加入币种
        csvBuilder.append("交易ID,时间,类型,分类,金额,资产账户,记录标识,备注,二级分类,币种\n");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);

        for (Transaction t : transactions) {
            csvBuilder.append(t.id).append(",");
            csvBuilder.append(sdf.format(new Date(t.date))).append(",");
            String typeStr = (t.type == 0) ? "支出" : (t.type == 1 ? "收入" : "其他");
            csvBuilder.append(typeStr).append(",");
            csvBuilder.append(escapeCsv(t.category)).append(",");
            csvBuilder.append(t.amount).append(",");
            String assetName = assetMap.get(t.assetId);
            if (assetName == null) assetName = "未知账户";
            csvBuilder.append(escapeCsv(assetName)).append(",");
            csvBuilder.append(escapeCsv(t.note)).append(",");
            csvBuilder.append(escapeCsv(t.remark)).append(",");
            csvBuilder.append(escapeCsv(t.subCategory)).append(",");
            String currency = (t.currencySymbol == null) ? "¥" : t.currencySymbol;
            csvBuilder.append(escapeCsv(currency)).append("\n"); // 【新增】多币种支持
        }

        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri)) {
            outputStream.write(csvBuilder.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    public static BackupData importFromExcel(Context context, Uri uri) throws Exception {
        List<String> lines = new ArrayList<>();
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }

        if (lines.isEmpty()) {
            throw new Exception("文件内容为空");
        }

        if (lines.get(0).startsWith("\ufeff")) {
            lines.set(0, lines.get(0).substring(1));
        }

        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> assets = new ArrayList<>();
        List<String> expenseCats = new ArrayList<>();
        List<String> incomeCats = new ArrayList<>();
        
        List<List<String>> transactionRows = new ArrayList<>();
        List<List<String>> assetRows = new ArrayList<>();
        List<List<String>> categoryRows = new ArrayList<>();
        List<List<String>> assistantRows = new ArrayList<>(); 
        List<List<String>> ruleRows = new ArrayList<>();
        List<List<String>> subCategoryRows = new ArrayList<>();
        List<List<String>> appPrefsRows = new ArrayList<>(); // 【新增】
        List<List<String>> renewalRows = new ArrayList<>(); // 【新增】


        // 默认状态：0=交易, 1=资产, 2=分类, 3=助手, 4=规则, 5=二级分类
        // 如果没有明确Header（旧版备份），默认认为是交易记录
        int currentSection = 0; 

        for (String line : lines) {
            String trimmed = line.trim();
            if (TextUtils.isEmpty(trimmed)) continue;

            // 检测区块头
            if (trimmed.contains("=== 交易记录 ===")) { // 新增检测
                currentSection = 0; continue;
            } else if (trimmed.contains("=== 资产账户列表 ===")) {
                currentSection = 1; continue;
            } else if (trimmed.contains("=== 分类预设配置 ===")) {
                currentSection = 2; continue;
            } else if (trimmed.contains("=== 二级分类配置 ===")) {
                currentSection = 5; continue;
            } else if (trimmed.contains("=== 记账助手配置 ===")) {
                currentSection = 3; continue;
            } else if (trimmed.contains("=== 自动资产规则 ===")) {
                currentSection = 4; continue;
            }  else if (trimmed.contains("=== 应用偏好设置 ===")) { // 【新增】
                currentSection = 6; continue;
            } else if (trimmed.contains("=== 自动续费设置 ===")) { // 【新增】
                currentSection = 7; continue;
            } else if (trimmed.startsWith("交易ID,") || trimmed.startsWith("ID,")
                    || trimmed.startsWith("分类类型,") || trimmed.startsWith("配置项,")
                    || trimmed.startsWith("应用包名,") || trimmed.startsWith("一级分类,")) {
                // 跳过表头
                continue;
            }

            List<String> tokens = parseCsvLine(line);
            if (tokens.isEmpty()) continue;

            if (currentSection == 0) transactionRows.add(tokens);
            else if (currentSection == 1) assetRows.add(tokens);
            else if (currentSection == 2) categoryRows.add(tokens);
            else if (currentSection == 3) assistantRows.add(tokens);
            else if (currentSection == 4) ruleRows.add(tokens);
            else if (currentSection == 5) subCategoryRows.add(tokens);
            else if (currentSection == 6) appPrefsRows.add(tokens); // 【新增】
            else if (currentSection == 7) renewalRows.add(tokens); // 【新增】
        }

        // 解析资产 (ID映射)
        Map<String, Integer> assetNameToIdMap = new HashMap<>();
        for (List<String> row : assetRows) {
            if (row.size() < 2) continue;
            try {
                int id = Integer.parseInt(row.get(0));
                String name = row.get(1);
                double amount = parseDoubleSafe(row.size() > 2 ? row.get(2) : "0");
                String typeStr = row.size() > 3 ? row.get(3) : "资产";
                String symbol = row.size() > 4 ? row.get(4) : "¥";

                // 【必须加上这一行】声明 included 变量，读取 Excel 第6列(索引为5)的数据
                boolean included = row.size() <= 5 || Boolean.parseBoolean(row.get(5));

                int type = 0;
                if ("负债".equals(typeStr)) type = 1;
                else if ("借出".equals(typeStr)) type = 2;
                AssetAccount asset = new AssetAccount(name, amount, type);
                asset.id = id;
                asset.currencySymbol = symbol;
                asset.svgIcon = row.size() > 6 ? row.get(6) : "";
                asset.assetCategory = row.size() > 7 ? row.get(7) : "";
                asset.isIncludedInTotal = included; // 【新增】计入总资产
                assets.add(asset);
                assetNameToIdMap.put(name, id);
            } catch (Exception e) {
                Log.e("BackupManager", "解析资产行失败", e);
            }
        }

        // 解析交易
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
        for (List<String> row : transactionRows) {
            // 至少要有到金额的列
            if (row.size() < 5) continue;
            try {
                Transaction t = new Transaction();
                try { t.id = Integer.parseInt(row.get(0)); } catch (Exception e) { t.id = 0; }
                Date date = sdf.parse(row.get(1));
                t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                String typeStr = row.get(2);
                t.type = "收入".equals(typeStr) ? 1 : ("支出".equals(typeStr) ? 0 : 2);
                t.category = row.get(3);
                t.amount = parseDoubleSafe(row.get(4));
                String assetName = (row.size() > 5) ? row.get(5) : "";
                t.assetId = assetNameToIdMap.containsKey(assetName) ? assetNameToIdMap.get(assetName) : 0;
                t.note = (row.size() > 6) ? row.get(6) : "";
                t.remark = (row.size() > 7) ? row.get(7) : "";
                t.subCategory = (row.size() > 8) ? row.get(8) : "";
                t.currencySymbol = (row.size() > 9) ? row.get(9) : "¥"; // 【新增】恢复多币种
                transactions.add(t);
            } catch (Exception e) {
                Log.e("BackupManager", "解析交易行失败", e);
            }
        }

        // 【修复】按照带类型的三列格式恢复配置。如果是旧版两列格式，则进行智能数据类型推断
        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
        for (List<String> row : appPrefsRows) {
            if (row.size() < 2) continue;

            String key = row.get(0);

            // 兼容旧版本：只有「键、值」两列的情况
            if (row.size() == 2) {
                String val = row.get(1);
                if ("true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val)) {
                    editor.putBoolean(key, Boolean.parseBoolean(val));
                } else if (val.matches("-?\\d+")) {
                    // 纯整数（识别 Int 或 Long，比如 budget_start_time 是个极大的 Long 时间戳）
                    try {
                        long longVal = Long.parseLong(val);
                        if (longVal >= Integer.MIN_VALUE && longVal <= Integer.MAX_VALUE) {
                            editor.putInt(key, (int) longVal);
                        } else {
                            editor.putLong(key, longVal);
                        }
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else if (val.matches("-?\\d+\\.\\d+")) {
                    // 浮点数（识别 Float，比如 budget_cat_交通 的 100.0）
                    try {
                        editor.putFloat(key, Float.parseFloat(val));
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else {
                    // 普通字符串（如 URI）
                    editor.putString(key, val);
                }
                continue;
            }

            // 新版本：包含「键、类型、值」三列的情况
            String type = row.get(1);
            String val = row.get(2);
            try {
                if ("Boolean".equals(type)) editor.putBoolean(key, Boolean.parseBoolean(val));
                else if ("Integer".equals(type)) editor.putInt(key, Integer.parseInt(val));
                else if ("Float".equals(type)) editor.putFloat(key, Float.parseFloat(val));
                else if ("Long".equals(type)) editor.putLong(key, Long.parseLong(val));
                else editor.putString(key, val);
            } catch (Exception e) {
                Log.e("BackupManager", "Excel解析配置行失败", e);
            }
        }
        editor.apply();
        // 解析分类
        for (List<String> row : categoryRows) {
            if (row.size() < 2) continue;
            String type = row.get(0);
            String name = row.get(1);
            if ("支出".equals(type)) {
                if (!expenseCats.contains(name)) expenseCats.add(name);
            } else if ("收入".equals(type)) {
                if (!incomeCats.contains(name)) incomeCats.add(name);
            }
        }

        // 解析二级分类
        Map<String, List<String>> restoredSubMap = new HashMap<>();
        for (List<String> row : subCategoryRows) {
            if (row.size() < 2) continue;
            String parent = row.get(0);
            String subsStr = row.get(1);
            if (!TextUtils.isEmpty(subsStr)) {
                String[] subsArr = subsStr.split("\\|");
                List<String> subList = new ArrayList<>();
                for (String s : subsArr) {
                    if (!TextUtils.isEmpty(s)) subList.add(s);
                }
                CategoryManager.saveSubCategories(context, parent, subList);
                restoredSubMap.put(parent, subList);
            }
        }

        // 解析助手配置
        BackupData.AssistantConfigData restoredConfig = new BackupData.AssistantConfigData();
        AssistantConfig currentConfig = new AssistantConfig(context);
        // 初始化为当前值，防止文件缺少配置
        restoredConfig.enableAutoTrack = currentConfig.isEnabled();
//        restoredConfig.enableRefund = currentConfig.isRefundEnabled();
        restoredConfig.enableAssets = currentConfig.isAssetsEnabled();
        restoredConfig.defaultAssetId = currentConfig.getDefaultAssetId();
        
        for (List<String> row : assistantRows) {
            if (row.size() < 2) continue;
            String key = row.get(0);
            String val = row.get(1);
            try {
                switch (key) {
                    case "自动记账开关": restoredConfig.enableAutoTrack = Boolean.parseBoolean(val); break;
                    case "退款监听": restoredConfig.enableRefund = Boolean.parseBoolean(val); break;
                    case "资产模块": restoredConfig.enableAssets = Boolean.parseBoolean(val); break;
                    case "默认资产ID": restoredConfig.defaultAssetId = Integer.parseInt(val); break;
                    case "工作日加班倍率": restoredConfig.weekdayRate = Float.parseFloat(val); break;
                    case "节假日加班倍率": restoredConfig.holidayRate = Float.parseFloat(val); break;
                    case "月薪底薪": restoredConfig.monthlyBaseSalary = Float.parseFloat(val); break;
                    case "支出关键字": restoredConfig.expenseKeywords = splitSet(val); break;
                    case "收入关键字": restoredConfig.incomeKeywords = splitSet(val); break;
                }
            } catch (Exception e) {
                Log.e("BackupManager", "解析配置行失败: " + key, e);
            }
        }
        restoreAssistantConfig(context, restoredConfig);

        // 解析自动资产规则
        List<String> restoredRules = new ArrayList<>();
        for (List<String> row : ruleRows) {
            if (row.size() < 3) continue;
            String pkg = row.get(0);
            String kw = row.get(1);
            try {
                int id = Integer.parseInt(row.get(2));
                AutoAssetManager.AssetRule rule = new AutoAssetManager.AssetRule(pkg, kw, id);
                AutoAssetManager.addRule(context, rule);
                restoredRules.add(rule.toString());
            } catch (Exception e) {
                Log.e("BackupManager", "解析规则行失败", e);
            }
        }

        // 【新增】解析自动续费设置并存入
        List<RenewalItem> restoredRenewals = new ArrayList<>();
        for (List<String> row : renewalRows) {
            if (row.size() < 1) continue;
            try {
                restoredRenewals.add(RenewalItem.fromJson(row.get(0)));
            } catch (Exception e) {
                // ignore
            }
        }
        if (!restoredRenewals.isEmpty()) {
            new AssistantConfig(context).saveRenewalList(restoredRenewals);
        }

        BackupData data = new BackupData(transactions, assets);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;
        data.assistantConfig = restoredConfig;
        data.autoAssetRules = restoredRules;
        data.subCategoryMap = restoredSubMap;
        return data;
    }

    // ============================================================================================
    // 微信账单导入 (支持 .xlsx 和 .csv)
    // ============================================================================================

    // 辅助方法：模糊匹配当前应用内的一级/二级分类，若都未匹配到则新建一级分类
    private static String[] matchOrCreateCategory(String rawCategory, int type, List<String> expCats, List<String> incCats, Map<String, List<String>> subCatMap) {
        if (TextUtils.isEmpty(rawCategory) || "/".equals(rawCategory)) {
            rawCategory = "其它";
        }

        List<String> targetList = (type == 1) ? incCats : expCats;

        // 1. 模糊匹配一级分类
        for (String cat : targetList) {
            if (rawCategory.contains(cat) || cat.contains(rawCategory)) {
                return new String[]{cat, ""};
            }
        }

        // 2. 模糊匹配二级分类
        for (String parentCat : targetList) {
            List<String> subs = subCatMap.get(parentCat);
            if (subs != null) {
                for (String sub : subs) {
                    if (rawCategory.contains(sub) || sub.contains(rawCategory)) {
                        return new String[]{parentCat, sub};
                    }
                }
            }
        }

        // 3. 都没有匹配到，新建并加入一级分类列表
        if (!targetList.contains(rawCategory)) {
            targetList.add(rawCategory);
        }
        return new String[]{rawCategory, ""};
    }

    public static BackupData importFromWeChat(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        try {
            return importWeChatAsExcel(context, uri, allAssets);
        } catch (Exception e) {
            return importWeChatAsCsv(context, uri, allAssets);
        }
    }

    private static BackupData importWeChatAsExcel(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取并构建现有分类及子分类的数据结构
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);
            boolean isDataSection = false;

            for (Row row : sheet) {
                if (row == null) continue;

                String firstColText = getCellText(row.getCell(0));

                if (firstColText.contains("交易时间")) {
                    isDataSection = true;
                    continue;
                }

                if (!isDataSection || row.getLastCellNum() < 7) continue;

                String timeStr = getCellText(row.getCell(0));
                if (TextUtils.isEmpty(timeStr) || !timeStr.contains("-")) continue;

                Transaction t = new Transaction();
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                try {
                    Date date = sdf.parse(timeStr.trim());
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }
                t.note = timeStr.trim();
                t.remark = getCellText(row.getCell(2));

                String typeStr = getCellText(row.getCell(4));
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0;
                }

                String amountStr = getCellText(row.getCell(5)).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = getCellText(row.getCell(6)).trim();
                int matchedId = matchAssetId(paymentMethod, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取微信的交易类型(第2列, 索引1)并匹配
                String rawCategory = getCellText(row.getCell(1)).trim();
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }

    // 辅助方法：安全获取 Excel 单元格内容
    private static String getCellText(Cell cell) {
        if (cell == null) return "";
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(cell.getDateCellValue());
                }
                // 返回纯数字，避免科学计数法导致的解析问题
                return String.valueOf(cell.getNumericCellValue());
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return "";
        }
    }

    // 回退使用的原生 CSV 解析方法
    private static BackupData importWeChatAsCsv(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (line.contains("交易时间") && line.contains("收/支") && line.contains("金额(元)")) {
                    isDataSection = true;
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                if (tokens.size() < 7) continue;

                Transaction t = new Transaction();
                String timeStr = tokens.get(0);
                try {
                    Date date = sdf.parse(timeStr);
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }

                t.note = timeStr;
                t.remark = tokens.get(2);

                String typeStr = tokens.get(4);
                if ("收入".equals(typeStr)) t.type = 1;
                else t.type = 0;

                String amountStr = tokens.get(5).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = tokens.get(6).trim();
                int matchedId = matchAssetId(paymentMethod, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取微信交易类型(通常在索引1)并匹配
                String rawCategory = tokens.size() > 1 ? tokens.get(1).trim() : "其它";
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }
    // 辅助方法：通过支付方式文本匹配当前项目中的资产ID
    private static int matchAssetId(String paymentMethod, List<AssetAccount> allAssets) {
        if (TextUtils.isEmpty(paymentMethod) || "/".equals(paymentMethod)) {
            return 0; // 无有效支付方式，不关联资产
        }

        if (allAssets != null) {
            for (AssetAccount asset : allAssets) {
                // 模糊匹配：例如微信的 "招商银行信用卡(1234)" 能够匹配上 app 里的 "招商银行" 或 "招商银行信用卡"
                if (paymentMethod.contains(asset.name) || asset.name.contains(paymentMethod)) {
                    return asset.id;
                }
            }
        }
        return 0; // 未匹配到任何现有资产，设为默认(0)
    }

    // ============================================================================================
    // 支付宝账单导入 (支持 CSV, 动态列索引与双重编码尝试)
    // ============================================================================================
    public static BackupData importFromAlipay(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        BackupData data = parseAlipayCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseAlipayCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseAlipayCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            // 新增 tradeCatIdx 用于定位“交易分类”列
            int timeIdx = -1, typeIdx = -1, amountIdx = -1, descIdx = -1, paymentIdx = -1, tradeCatIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (isDataSection && line.startsWith("---")) break;

                if (!isDataSection && line.contains("交易时间") && line.contains("收/支") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if (h.contains("交易时间")) timeIdx = i;
                        else if (h.contains("收/支")) typeIdx = i;
                        else if (h.contains("金额")) amountIdx = i;
                        else if (h.contains("商品说明") || h.contains("商品名称")) descIdx = i;
                        else if (h.contains("收/付款方式")) paymentIdx = i;
                        else if (h.contains("交易分类")) tradeCatIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(timeIdx, typeIdx), Math.max(amountIdx, descIdx));
                maxRequiredIdx = Math.max(maxRequiredIdx, paymentIdx);
                maxRequiredIdx = Math.max(maxRequiredIdx, tradeCatIdx); // 把交易分类也算进下限检查

                if (timeIdx == -1 || typeIdx == -1 || amountIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                Transaction t = new Transaction();
                String timeStr = tokens.get(timeIdx).trim();
                try {
                    Date date = sdf.parse(timeStr);
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }

                t.note = timeStr;
                t.remark = (descIdx != -1) ? tokens.get(descIdx).trim() : "";

                String typeStr = tokens.get(typeIdx).trim();
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0;
                }

                String amountStr = tokens.get(amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = (paymentIdx != -1) ? tokens.get(paymentIdx).trim() : "";
                int matchedId = matchAssetId(paymentMethod, allAssets);

                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取支付宝交易分类进行匹配
                String rawCategory = (tradeCatIdx != -1) ? tokens.get(tradeCatIdx).trim() : "其它";
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }
    // ... (rest of the helper methods: restoreAssistantConfig, joinSet, splitSet, parseCsvLine, parseDoubleSafe, escapeCsv remain unchanged) ...
    private static void restoreAssistantConfig(Context context, BackupData.AssistantConfigData cd) {
        if (cd == null) return;
        AssistantConfig config = new AssistantConfig(context);
        config.setEnabled(cd.enableAutoTrack);
//        config.setRefundEnabled(cd.enableRefund);
        config.setAssetsEnabled(cd.enableAssets);
        config.setDefaultAssetId(cd.defaultAssetId);
        config.setWeekdayOvertimeRate(cd.weekdayRate);
        config.setHolidayOvertimeRate(cd.holidayRate);
        config.setMonthlyBaseSalary(cd.monthlyBaseSalary);

        if (cd.expenseKeywords != null) {
            for (String k : cd.expenseKeywords) config.addExpenseKeyword(k);
        }
        if (cd.incomeKeywords != null) {
            for (String k : cd.incomeKeywords) config.addIncomeKeyword(k);
        }
    }

    private static String joinSet(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append("|");
            sb.append(s);
        }
        return sb.toString();
    }

    private static Set<String> splitSet(String val) {
        Set<String> set = new HashSet<>();
        if (TextUtils.isEmpty(val)) return set;
        String[] parts = val.split("\\|");
        for (String p : parts) {
            if (!TextUtils.isEmpty(p)) set.add(p);
        }
        return set;
    }

    private static List<String> parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '\"') {
                    sb.append('\"'); i++; 
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                tokens.add(sb.toString()); sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString());
        return tokens;
    }

    private static double parseDoubleSafe(String val) {
        try { return Double.parseDouble(val); } catch (Exception e) { return 0.0; }
    }
    
    private static String escapeCsv(String value) {
        if (value == null) return "";
        String result = value.replace("\"", "\"\""); 
        if (result.contains(",") || result.contains("\n") || result.contains("\"")) {
            return "\"" + result + "\"";
        }
        return result;
    }

    // ============================================================================================
    // WebDAV 备份上传
    // ============================================================================================
    public static void uploadToWebDAV(Context context, String webdavUrl, String username, String password, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();
        if (goals == null) goals = new ArrayList<>();
        Gson gson = new Gson();
        BackupData data = new BackupData(transactions, assets, goals);

        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;

        Map<String, List<String>> subMap = new HashMap<>();
        List<String> allCats = new ArrayList<>(expenseCats);
        allCats.addAll(incomeCats);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                subMap.put(parent, subs);
            }
        }
        data.subCategoryMap = subMap;

        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        List<String> ruleStrings = new ArrayList<>();
        for (AutoAssetManager.AssetRule rule : rules) {
            ruleStrings.add(rule.toString());
        }
        data.autoAssetRules = ruleStrings;

        AssistantConfig config = new AssistantConfig(context);
        BackupData.AssistantConfigData configData = new BackupData.AssistantConfigData();
        configData.enableAutoTrack = config.isEnabled();
        configData.enableAssets = config.isAssetsEnabled();
        configData.defaultAssetId = config.getDefaultAssetId();
        configData.expenseKeywords = config.getExpenseKeywords();
        configData.incomeKeywords = config.getIncomeKeywords();
        configData.weekdayRate = config.getWeekdayOvertimeRate();
        configData.holidayRate = config.getHolidayOvertimeRate();
        configData.monthlyBaseSalary = config.getMonthlyBaseSalary();

        data.assistantConfig = configData;
        data.renewalList = config.getRenewalList();

        // 【多账本 / AA & 周期记账】同步导出账本列表、AA 数据与周期规则
        AppDatabase db = AppDatabase.getDatabase(context);
        data.ledgers = db.ledgerDao().getAllLedgersSync();
        data.aaMembers = db.aaLedgerDao().getAllMembersGlobalSync();
        data.aaExpenses = db.aaLedgerDao().getAllExpensesGlobalSync();
        data.recurringRules = db.recurringRuleDao().getAllRulesSync();
        data.bigItems = db.bigItemDao().getAllBigItemsSync();
        populateV9Data(db, data);

        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        Map<String, BackupData.PrefItem> prefsMap = new HashMap<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (entry.getValue() != null) {
                String type = entry.getValue().getClass().getSimpleName();
                prefsMap.put(entry.getKey(), new BackupData.PrefItem(type, String.valueOf(entry.getValue())));
            }
        }
        data.appPreferences = prefsMap;

        String jsonString = gson.toJson(data);

        // 1. 构建目录 URL 和 Basic 认证
        String dirUrlStr = webdavUrl;
        if (!dirUrlStr.endsWith("/")) dirUrlStr += "/";

        String auth = username + ":" + password;
        String encodedAuth = android.util.Base64.encodeToString(auth.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);

        // 2. [新增] 尝试自动创建目标文件夹 (MKCOL)
        // 解决坚果云等网盘在目标文件夹不存在时直接 PUT 会报 404 / 409 的问题
        try {
            java.net.URL dirUrl = new java.net.URL(dirUrlStr);
            java.net.HttpURLConnection dirConn = (java.net.HttpURLConnection) dirUrl.openConnection();
            dirConn.setRequestMethod("MKCOL");
            dirConn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            dirConn.setConnectTimeout(5000);
            dirConn.setReadTimeout(5000);
            dirConn.getResponseCode(); // 执行请求
            dirConn.disconnect();
        } catch (Exception e) {
            // 忽略异常：如果目录已存在，服务器通常会报 405 Method Not Allowed，这属于正常情况
        }

        // 3. 构建文件的完整上传 URL
        String fileUrlStr = dirUrlStr + "budget_backup.zip";
        java.net.URL url = new java.net.URL(fileUrlStr);
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();

        // 4. 配置 HTTP PUT 请求
        conn.setDoOutput(true);
        conn.setRequestMethod("PUT");
        conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
        conn.setRequestProperty("Content-Type", "application/zip");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);

        // 5. 将数据打包成 ZIP 流并直接写入网络连接
        try (OutputStream out = conn.getOutputStream();
             ZipOutputStream zos = new ZipOutputStream(out)) {
            ZipEntry entry = new ZipEntry(JSON_FILE_NAME);
            zos.putNextEntry(entry);
            zos.write(jsonString.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        // 6. 检查服务器响应码，提供更精准的错误提示
        int responseCode = conn.getResponseCode();
        if (responseCode == 404 || responseCode == 409) {
            throw new Exception("服务器返回 " + responseCode + "。请检查 WebDAV 地址是否拼写错误，或手动前往网盘新建该文件夹。");
        } else if (responseCode == 401) {
            throw new Exception("账号或密码(授权码)错误，服务器拒绝访问 (401)。");
        } else if (responseCode < 200 || responseCode >= 300) {
            throw new Exception("服务器返回错误状态码: " + responseCode + " - " + conn.getResponseMessage());
        }
    }

    /** v9：模板、存钱计划及其明细、真实资产快照随全量备份一起保存。 */
    private static void populateV9Data(AppDatabase db, BackupData data) {
        data.entryTemplates = db.entryTemplateDao().getAllForBackupSync();
        data.assetSnapshots = db.assetSnapshotDao().getAllSync();
        List<SavingPlan> plans = db.savingPlanDao().getAllForBackupSync();
        data.savingPlans = plans;
        List<SavingPlanEntry> entries = new ArrayList<>();
        if (plans != null) {
            for (SavingPlan plan : plans) {
                if (plan == null) continue;
                List<SavingPlanEntry> planEntries = db.savingPlanDao().getEntriesSync(plan.id);
                if (planEntries != null) entries.addAll(planEntries);
            }
        }
        data.savingPlanEntries = entries;
        ReimbursementClaimDao claimDao = db.reimbursementClaimDao();
        data.reimbursementClaims = claimDao.getAllClaimsSync();
        data.reimbursementClaimItems = claimDao.getAllClaimItemsForBackupSync();
        data.reimbursementClaimPayouts = claimDao.getAllPayoutsSync();
        data.reimbursementClaimAllocations = claimDao.getAllAllocationsSync();
    }

    // ============================================================================================
    // WebDAV 备份下载与同步
    // ============================================================================================
    public static BackupData downloadFromWebDAV(Context context, String webdavUrl, String username, String password) throws Exception {
        String targetUrl = webdavUrl;
        if (!targetUrl.endsWith("/")) targetUrl += "/";
        targetUrl += "budget_backup.zip"; // 下载固定的备份文件名

        java.net.URL url = new java.net.URL(targetUrl);
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();

        // 1. 配置 HTTP GET 请求和 Basic 认证
        conn.setRequestMethod("GET");
        String auth = username + ":" + password;
        String encodedAuth = android.util.Base64.encodeToString(auth.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
        conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);

        // 2. 检查服务器响应码
        int responseCode = conn.getResponseCode();
        if (responseCode == 404) {
            throw new Exception("服务器上找不到备份文件，请先在其他设备上执行“上传数据”。");
        } else if (responseCode < 200 || responseCode >= 300) {
            throw new Exception("服务器返回错误状态码: " + responseCode + " - " + conn.getResponseMessage());
        }

        // 3. 将网络流转为 ZIP 流并解析内部的 JSON 文件
        try (InputStream inputStream = conn.getInputStream();
             ZipInputStream zis = new ZipInputStream(inputStream)) {

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().equals(JSON_FILE_NAME)) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    Gson gson = new Gson();
                    BackupData data = gson.fromJson(sb.toString(), BackupData.class);

                    // --- 开始恢复应用配置 ---
                    // 【新增】恢复一级支出分类
                    if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                        CategoryManager.saveExpenseCategories(context, data.expenseCategories);
                    }

                    // 【新增】恢复一级收入分类
                    if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                        CategoryManager.saveIncomeCategories(context, data.incomeCategories);
                    }

                    if (data.autoAssetRules != null && !data.autoAssetRules.isEmpty()) {
                        for (String ruleStr : data.autoAssetRules) {
                            AutoAssetManager.AssetRule rule = AutoAssetManager.AssetRule.fromString(ruleStr);
                            if (rule != null) {
                                AutoAssetManager.addRule(context, rule);
                            }
                        }
                    }

                    if (data.assistantConfig != null) {
                        restoreAssistantConfig(context, data.assistantConfig);
                    }

                    if (data.subCategoryMap != null) {
                        for (Map.Entry<String, List<String>> entryMap : data.subCategoryMap.entrySet()) {
                            CategoryManager.saveSubCategories(context, entryMap.getKey(), entryMap.getValue());
                        }
                    }

                    if (data.renewalList != null) {
                        new AssistantConfig(context).saveRenewalList(data.renewalList);
                    }

                    // 【多账本】恢复账本列表并兼容老版本备份（缺省 ledgerId 回落至默认账本 1）
                    restoreLedgersAndNormalizeRecords(context, data, true);

                    if (data.appPreferences != null) {
                        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
                        for (Map.Entry<String, BackupData.PrefItem> entryMap : data.appPreferences.entrySet()) {
                            String key = entryMap.getKey();
                            BackupData.PrefItem item = entryMap.getValue();
                            if (item == null || item.value == null) continue;
                            try {
                                switch (item.type) {
                                    case "Boolean": editor.putBoolean(key, Boolean.parseBoolean(item.value)); break;
                                    case "Integer": editor.putInt(key, Integer.parseInt(item.value)); break;
                                    case "Float": editor.putFloat(key, Float.parseFloat(item.value)); break;
                                    case "Long": editor.putLong(key, Long.parseLong(item.value)); break;
                                    default: editor.putString(key, item.value); break;
                                }
                            } catch (Exception e) {
                                Log.e("BackupManager", "恢复配置异常", e);
                            }
                        }
                        editor.apply();
                        com.example.budgetapp.util.LedgerManager.reloadFromPreferences(context);
                    }
                    return data; // 返回解析后的数据供数据库操作
                }
            }
        }
        throw new Exception("备份文件中未找到有效的数据。");
    }

    /**
     * 【多账本】恢复账本列表并兼容老版本备份：
     * - 若备份含 ledgers：清洗非空字段与 AA 约束后入库（replaceAll=true 时先清空旧账本），并确保至少存在一个默认普通账本。
     * - 若为老版本备份（ledgers 为空）：保留/确保默认账本 id=1 存在。
     * - 遍历 data.records，缺省或无效 ledgerId 统一回落至默认账本（兜底 1L）。
     */
    private static void restoreLedgersAndNormalizeRecords(Context context, BackupData data, boolean replaceAll) {
        if (data == null) return;
        final List<com.example.budgetapp.database.LedgerEntity> sanitizedLedgers = new ArrayList<>();
        final Set<Long> validLedgerIds = new HashSet<>();
        long fallbackDefaultId = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;

        if (data.ledgers != null && !data.ledgers.isEmpty()) {
            boolean hasDefaultNormal = false;
            for (com.example.budgetapp.database.LedgerEntity src : data.ledgers) {
                if (src == null) continue;
                if (src.syncId == null || src.syncId.trim().isEmpty()) {
                    src.syncId = java.util.UUID.randomUUID().toString();
                }
                if (src.name == null || src.name.trim().isEmpty()) {
                    src.name = "日常账本";
                }
                if (src.description == null) {
                    src.description = "";
                }
                if (!com.example.budgetapp.database.LedgerEntity.TYPE_AA.equals(src.type)) {
                    src.type = com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL;
                }
                if (src.isAaMode()) {
                    src.includeInTotal = false;
                    src.isDefault = false;
                }
                if (src.isDefault && src.isNormalMode()) {
                    if (!hasDefaultNormal) {
                        hasDefaultNormal = true;
                        if (src.id > 0L) fallbackDefaultId = src.id;
                    } else {
                        src.isDefault = false;
                    }
                }
                sanitizedLedgers.add(src);
                if (src.id > 0L) {
                    validLedgerIds.add(src.id);
                }
            }
            if (!hasDefaultNormal) {
                com.example.budgetapp.database.LedgerEntity firstNormal = null;
                for (com.example.budgetapp.database.LedgerEntity l : sanitizedLedgers) {
                    if (l.isNormalMode()) {
                        firstNormal = l;
                        break;
                    }
                }
                if (firstNormal != null) {
                    firstNormal.isDefault = true;
                    if (firstNormal.id > 0L) fallbackDefaultId = firstNormal.id;
                } else {
                    com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                            "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                    def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                    def.isDefault = true;
                    sanitizedLedgers.add(0, def);
                    validLedgerIds.add(def.id);
                    fallbackDefaultId = def.id;
                }
            }
        }

        // 老版本备份或引用无效 ledgerId 的账单统一回落至默认账本
        if (data.records != null) {
            for (Transaction t : data.records) {
                if (t == null) continue;
                if (t.ledgerId <= 0L) {
                    t.ledgerId = fallbackDefaultId;
                } else if (!validLedgerIds.isEmpty() && !validLedgerIds.contains(t.ledgerId)) {
                    t.ledgerId = fallbackDefaultId;
                }
            }
        }

        final Context appCtx = context.getApplicationContext();
        final long finalFallbackDefaultId = fallbackDefaultId;
        Runnable persistTask = () -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appCtx);
                db.runInTransaction(() -> {
                    if (!sanitizedLedgers.isEmpty()) {
                        if (replaceAll) {
                            db.ledgerDao().deleteAll();
                        }
                        db.ledgerDao().insertAll(sanitizedLedgers);
                    }
                    // 【AA 记账】恢复 AA 成员与分摊账单（老版本备份为空时跳过）
                    if (replaceAll) {
                        db.aaLedgerDao().deleteAllMembers();
                        db.aaLedgerDao().deleteAllExpenses();
                        db.aaLedgerDao().deleteAllPendingOps();
                    }
                    if (data.aaMembers != null && !data.aaMembers.isEmpty()) {
                        db.aaLedgerDao().upsertMembers(data.aaMembers);
                    }
                    if (data.aaExpenses != null && !data.aaExpenses.isEmpty()) {
                        db.aaLedgerDao().upsertExpenses(data.aaExpenses);
                    }
                    // 确保默认普通账本始终存在
                    if (db.ledgerDao().getDefaultLedgerSync() == null) {
                        List<com.example.budgetapp.database.LedgerEntity> all = db.ledgerDao().getAllLedgersSync();
                        com.example.budgetapp.database.LedgerEntity firstNormal = null;
                        if (all != null) {
                            for (com.example.budgetapp.database.LedgerEntity l : all) {
                                if (l != null && l.isNormalMode()) {
                                    firstNormal = l;
                                    break;
                                }
                            }
                        }
                        if (firstNormal != null) {
                            db.ledgerDao().clearDefaultFlag();
                            db.ledgerDao().setDefaultById(firstNormal.id);
                        } else {
                            com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                                    "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                            def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                            def.isDefault = true;
                            db.ledgerDao().insert(def);
                        }
                    }
                });
                // 若当前激活账本已不存在，重置为默认账本
                long activeId = com.example.budgetapp.util.LedgerManager.getActiveLedgerId(appCtx);
                if (activeId > com.example.budgetapp.util.LedgerManager.TOTAL_LEDGER_ID
                        && db.ledgerDao().getLedgerByIdSync(activeId) == null) {
                    com.example.budgetapp.util.LedgerManager.setActiveLedgerId(appCtx, finalFallbackDefaultId);
                }
            } catch (Throwable e) {
                Log.e("BackupManager", "恢复多账本数据失败", e);
            }
        };

        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            AppDatabase.databaseWriteExecutor.execute(persistTask);
        } else {
            persistTask.run();
        }
    }

    // ============================================================================================
    // WebDAV 自动同步辅助方法
    // ============================================================================================
    
    /**
     * 触发 WebDAV 自动上传（如果已启用自动同步）
     * 此方法会在后台线程执行，不会阻塞主线程
     * 
     * @param context 上下文
     */
    public static void triggerAutoUploadIfEnabled(Context context) {
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) {
            return; // 演示模式下禁止自动上传，避免覆盖云端真实备份
        }
        SharedPreferences prefs = context.getSharedPreferences("webdav_prefs", Context.MODE_PRIVATE);
        boolean autoSyncEnabled = prefs.getBoolean("webdav_auto_sync", false);
        
        if (!autoSyncEnabled) {
            return; // 自动同步未启用，直接返回
        }
        
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = prefs.getString("webdav_password", "");
        
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return; // 配置不完整，直接返回
        }
        
        // 在后台线程执行上传
        new Thread(() -> {
            try {
                com.example.budgetapp.database.AppDatabase db = com.example.budgetapp.database.AppDatabase.getDatabase(context);
                
                // 获取需要备份的数据
                List<com.example.budgetapp.database.Transaction> transactions = db.transactionDao().getAllTransactionsSync();
                List<com.example.budgetapp.database.AssetAccount> assets = db.assetAccountDao().getAllAssetsSync();
                List<com.example.budgetapp.database.Goal> goals = db.goalDao().getAllGoalsSync();
                
                // 执行上传
                uploadToWebDAV(context, url, username, password, transactions, assets, goals);
                
                // 保存备份时间
                prefs.edit()
                        .putLong("webdav_last_backup_time", System.currentTimeMillis())
                        .apply();
                
                Log.d("BackupManager", "WebDAV 自动上传成功");
            } catch (Exception e) {
                Log.e("BackupManager", "WebDAV 自动上传失败: " + e.getMessage(), e);
                // 静默失败，不打扰用户
            }
        }).start();
    }

    public static class ImportResult {
        public final int recordCount;
        public final int assetCount;
        public final long batchId;

        public ImportResult(int recordCount, int assetCount) {
            this(recordCount, assetCount, 0L);
        }

        public ImportResult(int recordCount, int assetCount, long batchId) {
            this.recordCount = recordCount;
            this.assetCount = assetCount;
            this.batchId = batchId;
        }
    }

    /**
     * 在事务中同步导入资产和交易记录，并将账单的 assetId / relatedAssetId
     * 从旧备份中的资产 ID 映射为新数据库中的真实资产 ID，防止恢复后账单关联资产错乱。
     * 必须在后台线程调用。
     */
    public static ImportResult importBackupDataToDb(Context context, BackupData data, boolean deduplicate) {
        return importBackupDataToDb(context, data, deduplicate, null);
    }

    /**
     * 与三参版本相同；提供 sourceInfo 时在同一导入事务内额外记录导入批次与每条入账账单的指纹。
     * 旧调用方（备份恢复等）传 null，不产生导入批次。
     */
    public static ImportResult importBackupDataToDb(Context context, BackupData data, boolean deduplicate,
                                                    ImportBatchManager.SourceInfo sourceInfo) {
        if (data == null) return new ImportResult(0, 0, 0L);

        Context appContext = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(appContext);
        final int[] counts = new int[2]; // [0]=recordCount, [1]=assetCount
        final long[] batchIdHolder = new long[1];
        final List<Transaction> insertedTransactions = sourceInfo == null ? null : new ArrayList<>();

        db.runInTransaction(() -> {
            List<AssetAccount> existingAssets = db.assetAccountDao().getAllAssetsSync();
            if (existingAssets == null) existingAssets = new ArrayList<>();
            Map<Integer, Integer> assetIdMap = new HashMap<>();

            if (data.assets != null && !data.assets.isEmpty()) {
                for (AssetAccount a : data.assets) {
                    int oldId = a.id;
                    AssetAccount matched = deduplicate ? findMatchingAsset(a, existingAssets) : null;
                    if (matched != null) {
                        if (oldId > 0) assetIdMap.put(oldId, matched.id);
                    } else {
                        a.id = 0;
                        int newId = (int) db.assetAccountDao().insertAndReturnId(a);
                        a.id = newId;
                        existingAssets.add(a);
                        if (oldId > 0) assetIdMap.put(oldId, newId);
                        counts[1]++;
                    }
                }
            }

            if (data.assistantConfig != null && data.assistantConfig.defaultAssetId > 0) {
                Integer mappedDefaultId = assetIdMap.get(data.assistantConfig.defaultAssetId);
                if (mappedDefaultId != null) {
                    new AssistantConfig(appContext).setDefaultAssetId(mappedDefaultId);
                }
            }

            if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                CategoryManager.saveExpenseCategories(appContext, data.expenseCategories);
            }
            if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                CategoryManager.saveIncomeCategories(appContext, data.incomeCategories);
            }
            if (data.subCategoryMap != null && !data.subCategoryMap.isEmpty()) {
                for (Map.Entry<String, List<String>> entry : data.subCategoryMap.entrySet()) {
                    CategoryManager.saveSubCategories(appContext, entry.getKey(), entry.getValue());
                }
            }

            List<Transaction> existingTxs = deduplicate ? db.transactionDao().getAllTransactionsSync() : new ArrayList<>();
            if (existingTxs == null) existingTxs = new ArrayList<>();
            Map<Integer, Integer> restoredTxIds = new HashMap<>();

            if (data.records != null && !data.records.isEmpty()) {
                for (Transaction t : data.records) {
                    if (t.assetId > 0 && assetIdMap.containsKey(t.assetId)) {
                        t.assetId = assetIdMap.get(t.assetId);
                    }
                    if (!deduplicate || !isDuplicateTransaction(t, existingTxs)) {
                        int oldTxId = t.id;
                        t.id = 0;
                        long insertedId = db.transactionDao().insertAndReturnId(t);
                        if (insertedId > 0 && insertedId <= Integer.MAX_VALUE) {
                            t.id = (int) insertedId;
                            if (oldTxId > 0) restoredTxIds.put(oldTxId, t.id);
                        }
                        if (insertedTransactions != null && t.id > 0) {
                            insertedTransactions.add(t);
                        }
                        if (deduplicate) existingTxs.add(t);
                        counts[0]++;
                    }
                }
            }

            // v9 新数据：在同一事务内随资产/账单一起恢复，旧备份缺少这些字段时保持现库不变。
            restoreV9DataIntoDb(db, data, assetIdMap, restoredTxIds, deduplicate);

            // 导入批次与账单同一事务写入；任一步失败都会整体回滚。
            if (sourceInfo != null && insertedTransactions != null && !insertedTransactions.isEmpty()) {
                long now = System.currentTimeMillis();
                ImportBatch batch = new ImportBatch();
                batch.sourceName = sourceInfo.sourceName.isEmpty() ? "未知来源" : sourceInfo.sourceName;
                batch.fileName = sourceInfo.fileName;
                batch.fileHash = sourceInfo.fileHash;
                batch.createdAt = now;
                batch.totalRows = sourceInfo.totalRows > 0 ? sourceInfo.totalRows : insertedTransactions.size();
                batch.insertedCount = insertedTransactions.size();
                batch.skippedCount = Math.max(0, batch.totalRows - batch.insertedCount);
                batch.undoneCount = 0;
                batch.status = ImportBatch.STATUS_ACTIVE;
                batch.summary = sourceInfo.summary;
                long newBatchId = db.importBatchDao().insert(batch);
                for (Transaction inserted : insertedTransactions) {
                    ImportBatchItem item = new ImportBatchItem();
                    item.batchId = newBatchId;
                    item.transactionId = inserted.id;
                    item.rowFingerprint = ImportBatchFingerprint.transactionFingerprint(inserted);
                    item.state = ImportBatchItem.STATE_PENDING;
                    item.createdAt = now;
                    db.importBatchDao().insertItem(item);
                }
                batchIdHolder[0] = newBatchId;
            }
        });

        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
        triggerAutoUploadIfEnabled(appContext);
        return new ImportResult(counts[0], counts[1], batchIdHolder[0]);
    }

    /**
     * 恢复 v9 新增表。必须在 importBackupDataToDb 的同一事务内、资产与账单映射完成后调用。
     * 旧备份中四个列表为 null 时完全不动现有模板/计划/快照。
     */
    private static void restoreV9DataIntoDb(AppDatabase db, BackupData data,
                                            Map<Integer, Integer> assetIdMap,
                                            Map<Integer, Integer> restoredTxIds,
                                            boolean deduplicate) {
        // 1) 记账模板：归档状态一并保留，旧 assetId 映射到恢复后的资产 ID。
        if (data.entryTemplates != null) {
            List<EntryTemplate> existing = deduplicate
                    ? db.entryTemplateDao().getAllForBackupSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (EntryTemplate tpl : data.entryTemplates) {
                if (tpl == null) continue;
                tpl.id = 0;
                tpl.assetId = remapRestoredAssetId(tpl.assetId, assetIdMap);
                if (deduplicate && hasEquivalentTemplate(existing, tpl)) continue;
                long inserted = db.entryTemplateDao().insert(tpl);
                if (deduplicate && inserted > 0) existing.add(tpl);
            }
        }

        // 2) 存钱计划：计划与明细重新分配 ID；真实转账关联映射到恢复后的交易 ID。
        Map<Integer, Integer> planIdMap = new HashMap<>();
        if (data.savingPlans != null) {
            List<SavingPlan> existing = deduplicate
                    ? db.savingPlanDao().getAllForBackupSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (SavingPlan plan : data.savingPlans) {
                if (plan == null) continue;
                int oldPlanId = plan.id;
                plan.id = 0;
                plan.sourceAssetId = remapRestoredAssetId(plan.sourceAssetId, assetIdMap);
                plan.targetAssetId = remapRestoredAssetId(plan.targetAssetId, assetIdMap);
                if (plan.sourceAssetId <= 0 || plan.targetAssetId <= 0
                        || plan.sourceAssetId == plan.targetAssetId) {
                    // 关联账户已不在备份中：保留计划进度，降级为只记进度，绝不指向错误的账户。
                    plan.sourceAssetId = 0;
                    plan.targetAssetId = 0;
                }
                if (deduplicate && hasEquivalentSavingPlan(existing, plan)) continue;
                long newId = db.savingPlanDao().insert(plan);
                if (newId > 0 && newId <= Integer.MAX_VALUE) {
                    plan.id = (int) newId;
                    if (oldPlanId > 0) planIdMap.put(oldPlanId, plan.id);
                    if (deduplicate) existing.add(plan);
                }
            }
        }
        if (data.savingPlanEntries != null) {
            for (SavingPlanEntry entry : data.savingPlanEntries) {
                if (entry == null) continue;
                Integer mappedPlanId = planIdMap.get(entry.planId);
                if (mappedPlanId == null) continue;
                entry.id = 0;
                entry.planId = mappedPlanId;
                if (entry.transactionId > 0) {
                    Integer mappedTxId = restoredTxIds.get(entry.transactionId);
                    entry.transactionId = mappedTxId != null ? mappedTxId : 0;
                }
                db.savingPlanDao().insertEntry(entry);
            }
        }

        // 3) 真实资产快照：只映射能确定归属的账户，保留原始日期/币种/数值与历史轨迹。
        if (data.assetSnapshots != null) {
            for (AssetSnapshot snapshot : data.assetSnapshots) {
                if (snapshot == null) continue;
                Integer mappedAccountId = assetIdMap.get(snapshot.accountId);
                if (mappedAccountId == null || mappedAccountId <= 0) continue;
                snapshot.id = 0;
                snapshot.accountId = mappedAccountId;
                db.assetSnapshotDao().upsert(snapshot);
            }
        }
        restoreClaimDataIntoDb(db, data, assetIdMap, restoredTxIds, deduplicate);
    }

    /** v10：报销单及明细/到账/分摊。必须位于资产与交易 ID 映射完成后、同一恢复事务内。 */
    private static void restoreClaimDataIntoDb(AppDatabase db, BackupData data,
                                               Map<Integer, Integer> assetIdMap,
                                               Map<Integer, Integer> restoredTxIds,
                                               boolean deduplicate) {
        if (data.reimbursementClaims == null && data.reimbursementClaimItems == null
                && data.reimbursementClaimPayouts == null && data.reimbursementClaimAllocations == null) {
            return;
        }
        ReimbursementClaimDao dao = db.reimbursementClaimDao();
        Map<Integer, Integer> claimIdMap = new HashMap<>();
        Map<Long, Long> payoutIdMap = new HashMap<>();

        if (data.reimbursementClaims != null) {
            List<ReimbursementClaim> existing = deduplicate ? dao.getAllClaimsSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (ReimbursementClaim claim : data.reimbursementClaims) {
                if (claim == null) continue;
                int oldId = claim.id;
                claim.id = 0;
                if (deduplicate && hasEquivalentClaim(existing, claim)) continue;
                long newId = dao.insert(claim);
                if (newId > 0 && newId <= Integer.MAX_VALUE) {
                    claim.id = (int) newId;
                    if (oldId > 0) claimIdMap.put(oldId, claim.id);
                    if (deduplicate) existing.add(claim);
                }
            }
        }

        if (data.reimbursementClaimItems != null) {
            for (ReimbursementClaimItem item : data.reimbursementClaimItems) {
                if (item == null) continue;
                Integer newClaimId = claimIdMap.get(item.claimId);
                Integer newTxId = restoredTxIds.get(item.transactionId);
                if (newClaimId == null || newTxId == null) continue;
                item.id = 0;
                item.claimId = newClaimId;
                item.transactionId = newTxId;
                dao.insertItem(item);
            }
        }

        if (data.reimbursementClaimPayouts != null) {
            for (ReimbursementClaimPayout payout : data.reimbursementClaimPayouts) {
                if (payout == null) continue;
                Integer newClaimId = claimIdMap.get(payout.claimId);
                if (newClaimId == null) continue;
                long oldPayoutId = payout.id;
                payout.id = 0;
                payout.claimId = newClaimId;
                payout.assetId = remapRestoredAssetId(payout.assetId, assetIdMap);
                long newPayoutId = dao.insertPayout(payout);
                if (newPayoutId > 0) {
                    payout.id = newPayoutId;
                    if (oldPayoutId > 0) payoutIdMap.put(oldPayoutId, newPayoutId);
                }
            }
        }

        if (data.reimbursementClaimAllocations != null) {
            for (ReimbursementClaimAllocation allocation : data.reimbursementClaimAllocations) {
                if (allocation == null) continue;
                Long newPayoutId = payoutIdMap.get(allocation.payoutId);
                Integer newTxId = restoredTxIds.get(allocation.transactionId);
                if (newPayoutId == null || newTxId == null) continue;
                allocation.id = 0;
                allocation.payoutId = newPayoutId;
                allocation.transactionId = newTxId;
                dao.insertAllocation(allocation);
            }
        }
    }

    private static boolean hasEquivalentClaim(List<ReimbursementClaim> existing, ReimbursementClaim incoming) {
        if (existing == null || incoming == null) return false;
        for (ReimbursementClaim item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.title, incoming.title)
                    && Objects.equals(item.payer, incoming.payer)
                    && Objects.equals(item.currencySymbol, incoming.currencySymbol)
                    && item.createdAt == incoming.createdAt) {
                return true;
            }
        }
        return false;
    }

    private static int remapRestoredAssetId(int oldId, Map<Integer, Integer> assetIdMap) {
        if (oldId <= 0) return 0;
        Integer mapped = assetIdMap.get(oldId);
        return mapped != null && mapped > 0 ? mapped : 0;
    }

    /**
     * WebDAV“整库覆盖”专用：调用方已经在同一事务清理并重插账单/资产（保留原 ID），
     * 这里按原 ID 覆盖 v9 新表，使模板账户、计划账户、计划明细及交易关联继续有效。
     * 老备份字段为 null 时不清本机对应表。
     */
    public static void restoreV9DataReplace(AppDatabase db, BackupData data) {
        if (db == null || data == null) return;
        if (data.entryTemplates != null) {
            db.entryTemplateDao().deleteAll();
            for (EntryTemplate tpl : data.entryTemplates) {
                if (tpl == null) continue;
                db.entryTemplateDao().insert(tpl);
            }
        }
        if (data.savingPlans != null || data.savingPlanEntries != null) {
            db.savingPlanDao().deleteAllEntries();
            db.savingPlanDao().deleteAllPlans();
            if (data.savingPlans != null) {
                for (SavingPlan plan : data.savingPlans) {
                    if (plan == null) continue;
                    db.savingPlanDao().insert(plan);
                }
            }
            if (data.savingPlanEntries != null) {
                for (SavingPlanEntry entry : data.savingPlanEntries) {
                    if (entry == null) continue;
                    db.savingPlanDao().insertEntry(entry);
                }
            }
        }
        if (data.assetSnapshots != null) {
            db.assetSnapshotDao().deleteAll();
            for (AssetSnapshot snapshot : data.assetSnapshots) {
                if (snapshot == null) continue;
                db.assetSnapshotDao().upsert(snapshot);
            }
        }
        if (data.reimbursementClaims != null || data.reimbursementClaimItems != null
                || data.reimbursementClaimPayouts != null || data.reimbursementClaimAllocations != null) {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            dao.deleteAllAllocations();
            dao.deleteAllPayouts();
            dao.deleteAllItems();
            dao.deleteAllClaims();
            if (data.reimbursementClaims != null) {
                for (ReimbursementClaim claim : data.reimbursementClaims) {
                    if (claim != null) dao.insert(claim);
                }
            }
            if (data.reimbursementClaimItems != null) {
                for (ReimbursementClaimItem item : data.reimbursementClaimItems) {
                    if (item != null) dao.insertItem(item);
                }
            }
            if (data.reimbursementClaimPayouts != null) {
                for (ReimbursementClaimPayout payout : data.reimbursementClaimPayouts) {
                    if (payout != null) dao.insertPayout(payout);
                }
            }
            if (data.reimbursementClaimAllocations != null) {
                for (ReimbursementClaimAllocation allocation : data.reimbursementClaimAllocations) {
                    if (allocation != null) dao.insertAllocation(allocation);
                }
            }
        }
    }

    private static boolean hasEquivalentTemplate(List<EntryTemplate> existing, EntryTemplate incoming) {
        if (existing == null || incoming == null) return false;
        for (EntryTemplate item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.name, incoming.name)
                    && item.type == incoming.type
                    && Objects.equals(item.category, incoming.category)
                    && Math.abs(item.amount - incoming.amount) < 0.0001) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasEquivalentSavingPlan(List<SavingPlan> existing, SavingPlan incoming) {
        if (existing == null || incoming == null) return false;
        for (SavingPlan item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.name, incoming.name)
                    && Objects.equals(item.ruleType, incoming.ruleType)
                    && Objects.equals(item.frequency, incoming.frequency)
                    && item.periodCount == incoming.periodCount
                    && item.startDate == incoming.startDate
                    && item.startAmountCents == incoming.startAmountCents
                    && item.stepCents == incoming.stepCents
                    && item.targetCents == incoming.targetCents) {
                return true;
            }
        }
        return false;
    }

    private static AssetAccount findMatchingAsset(AssetAccount target, List<AssetAccount> existingList) {
        if (target == null || existingList == null) return null;
        for (AssetAccount ext : existingList) {
            if (Objects.equals(ext.name, target.name) && ext.type == target.type) {
                return ext;
            }
        }
        return null;
    }

    private static boolean isDuplicateTransaction(Transaction newTx, List<Transaction> existingList) {
        if (existingList == null || existingList.isEmpty()) return false;
        for (Transaction ext : existingList) {
            if (ext.date == newTx.date &&
                    ext.type == newTx.type &&
                    Math.abs(ext.amount - newTx.amount) < 0.01 &&
                    Objects.equals(ext.category, newTx.category) &&
                    Objects.equals(ext.subCategory, newTx.subCategory) &&
                    Objects.equals(ext.note, newTx.note) &&
                    Objects.equals(ext.remark, newTx.remark)) {
                return true;
            }
        }
        return false;
    }
}

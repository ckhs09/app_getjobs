package com.getjobs.mobile;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class JobRules {
    private static final String[] TITLE_REJECT = {
            "产品经理", "产品实习", "产品运营",
            "策划", "主美", "美术", "原画", "特效", "动画",
            "短剧", "编导", "文案", "经营", "管培",
            "训练师", "标注", "质检", "众包", "陪练",
            "销售", "客服", "电销", "主播", "带货",
            "老师", "讲师", "教务",
            "游戏ai策划", "ai策划", "ai美术", "ai产品", "ai漫剧", "漫剧",
            "资深", "专家", "总监", "负责人"
    };

    private static final String[] ACTIVE_PHRASES = {
            "刚刚活跃", "今日活跃", "昨日活跃", "3日内活跃", "本周活跃",
            "2周内活跃", "本月活跃",
            "近半年活跃", "半年前活跃", "2月内活跃", "3月内活跃", "4月内活跃",
            "5月内活跃", "在线"
    };

    private JobRules() {
    }

    static String evaluate(String title, String company, String salary, String detailText,
                           AppSettings settings) {
        return evaluate(title, company, "", salary, "", "", detailText, "", settings);
    }

    static String evaluate(String title, String company, String salary, String detailText,
                           String knownActive, AppSettings settings) {
        return evaluate(title, company, "", salary, "", "", detailText, knownActive, settings);
    }

    static String evaluate(String title, String company, String hrName, String salary,
                           String detailText, String knownActive, AppSettings settings) {
        return evaluate(title, company, hrName, salary, "", "", detailText,
                knownActive, settings);
    }

    static String evaluate(String title, String company, String hrName, String salary,
                           String experience, String degree, String detailText,
                           String knownActive, AppSettings settings) {
        return evaluate(title, company, hrName, salary, "", experience, degree,
                detailText, knownActive, settings);
    }

    static String evaluate(String title, String company, String hrName, String salary,
                           String location, String experience, String degree,
                           String detailText, String knownActive, AppSettings settings) {
        String plainTitle = safe(title);
        String plainCompany = safe(company);
        String plainHrName = safe(hrName);
        String plainSalary = safe(salary);
        String blob = (plainTitle + "\n" + plainCompany + "\n" + plainSalary + "\n" + safe(detailText))
                .toLowerCase(Locale.ROOT);

        if (containsAny(plainTitle, settings.jobBlacklist())) {
            return "岗位黑名单";
        }
        if (containsAny(plainCompany, settings.companyBlacklist())) {
            return "公司黑名单";
        }
        if (containsAny(plainHrName, settings.hrBlacklist())) {
            return "招聘者黑名单";
        }
        if (isObviouslyMismatchedTitle(plainTitle)) {
            return "岗位方向明显不匹配";
        }
        String qualificationReason = studentQualificationReason(
                plainTitle, safe(detailText), settings.graduationYear());
        if (!qualificationReason.isBlank()) return qualificationReason;
        String onsiteReason = onsiteCityReason(
                safe(detailText), safe(location), settings.onsiteCities());
        if (!onsiteReason.isBlank()) return onsiteReason;
        if (blob.contains("兼职") || blob.contains("日结") || blob.contains("小时工")) {
            return "纯兼职/日结";
        }
        boolean internship = blob.contains("实习") || blob.contains("intern");
        boolean dailyRate = isDailyRate(plainSalary);
        boolean internshipLike = internship || dailyRate;
        if (settings.strictInternshipConversion()
                && internshipLike && !hasConversionHint(blob)) {
            return "实习但未说明转正/留用/校招";
        }

        List<String> experienceFilters = settings.experienceFilters();
        if (!experienceFilters.isEmpty()) {
            if (safe(experience).isEmpty()) return "待确认：经验要求缺失";
            boolean matched = false;
            for (String selected : experienceFilters) {
                if (isExperienceAllowed(experience, selected)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return "经验要求不符合：" + experience;
        }
        List<String> degreeFilters = settings.degreeFilters();
        if (!degreeFilters.isEmpty()) {
            if (safe(degree).isEmpty()) return "待确认：学历要求缺失";
            boolean matched = false;
            for (String selected : degreeFilters) {
                if (isDegreeAllowed(degree, selected)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return "学历要求不符合：" + degree;
        }

        String active = firstNonBlank(knownActive, extractActiveStatus(detailText));
        if (!settings.hrWhitelist().isEmpty()) {
            if (active.isEmpty()) return "待确认：HR 活跃状态缺失";
            if (!isHrActiveAllowed(active, settings.hrWhitelist())) {
                return "HR 活跃状态不符合：" + active;
            }
        }
        if (!"不限".equals(settings.bossActiveFilter())) {
            if (active.isEmpty()) return "待确认：HR 活跃状态缺失";
            if (!isHrActiveAllowed(active,
                    java.util.Collections.singletonList(settings.bossActiveFilter()))) {
                return "HR 活跃状态不符合：" + active;
            }
        }

        double[] salaryRange = parseSalaryToMonthlyK(plainSalary);
        if (dailyRate) {
            if (salaryRange == null) return "待确认：实习日薪无法确认";
            if (!meetsMinimumDailyRate(plainSalary, 150)) {
                return "实习日薪低于 150 元";
            }
        }
        if (!internshipLike) {
            if (salaryRange == null) return "待确认：校招薪资无法确认";
            if (!isMonthlySalaryAcceptable(salaryRange,
                    settings.salaryMin(), settings.salaryMax())) {
                return "校招薪资不在 " + settings.salaryMin() + "-"
                        + settings.salaryMax() + "K";
            }
        }

        // 全国搜索只扩大发现范围；仅线下面试的岗位必须落在用户可接受城市内。
        return "";
    }

    static String studentQualificationReason(String title, String detail, int graduationYear) {
        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        if (graduationYear < currentYear) return "";
        String titleText = safe(title).toLowerCase(Locale.ROOT);
        String detailText = safe(detail).toLowerCase(Locale.ROOT);
        if (containsAny(detailText,
                "未毕业请勿投递", "未毕业勿投", "未毕业不要投", "不接受未毕业",
                "不接受在校", "暂不接受在校", "仅限已毕业", "只招已毕业",
                "需已毕业", "必须已毕业")) {
            return "岗位明确不招未毕业/在校生";
        }

        List<Integer> titleCohorts = extractCohortYears(titleText);
        if (!titleCohorts.isEmpty() && !titleCohorts.contains(graduationYear)) {
            return "届别不匹配：岗位限定 " + joinYears(titleCohorts)
                    + "，当前为 " + graduationYear + " 届";
        }
        for (String sentence : detailText.split("[。！？；\\n]")) {
            if (!containsAny(sentence, "仅限", "只招", "只接受", "面向")) continue;
            List<Integer> cohorts = extractCohortYears(sentence);
            if (!cohorts.isEmpty() && !cohorts.contains(graduationYear)) {
                return "届别不匹配：岗位限定 " + joinYears(cohorts)
                        + "，当前为 " + graduationYear + " 届";
            }
        }
        return "";
    }

    static String onsiteCityReason(String detail, String location, String acceptedCities) {
        String detailText = safe(detail).toLowerCase(Locale.ROOT);
        boolean onsiteOnly = containsAny(detailText,
                "只安排线下面试", "仅线下面试", "只接受线下面试",
                "必须线下面试", "必须到岗面试");
        if (!onsiteOnly) return "";
        String place = safe(location);
        if (place.isBlank()) return "待确认：仅线下面试但地点缺失";
        String normalizedLocation = normalizeCity(place);
        List<String> accepted = splitCities(acceptedCities);
        if (accepted.isEmpty()) return "待确认：仅线下面试但未配置可接受城市";
        for (String city : accepted) {
            String normalizedCity = normalizeCity(city);
            if (normalizedCity.equals("全国") || normalizedLocation.contains(normalizedCity)) {
                return "";
            }
        }
        return "仅线下面试且城市不在可接受范围：" + place;
    }

    private static List<Integer> extractCohortYears(String text) {
        List<Integer> years = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?<!\\d)(20)?(\\d{2})届").matcher(text);
        while (matcher.find()) {
            int year = Integer.parseInt(matcher.group(2));
            year += year < 70 ? 2000 : 1900;
            if (!years.contains(year)) years.add(year);
        }
        return years;
    }

    private static String joinYears(List<Integer> years) {
        StringBuilder builder = new StringBuilder();
        for (Integer year : years) {
            if (builder.length() > 0) builder.append('/');
            builder.append(year).append("届");
        }
        return builder.toString();
    }

    static List<String> splitCities(String raw) {
        List<String> result = new ArrayList<>();
        for (String item : safe(raw).split("[,，、;；\\s]+")) {
            String city = item.trim();
            if (!city.isBlank() && !result.contains(city)) result.add(city);
        }
        return result;
    }

    private static String normalizeCity(String value) {
        return safe(value).toLowerCase(Locale.ROOT)
                .replace("市", "").replace("省", "").trim();
    }

    private static String firstNonBlank(String first, String second) {
        return !safe(first).isEmpty() ? safe(first) : safe(second);
    }

    static boolean isObviouslyMismatchedTitle(String title) {
        if (title == null || title.isBlank()) return false;
        String lower = title.toLowerCase(Locale.ROOT);
        for (String term : TITLE_REJECT) {
            if (lower.contains(term)) return true;
        }
        return lower.contains("运营") && !lower.contains("应用");
    }

    static boolean hasConversionHint(String text) {
        String lower = JobRules.safe(text).toLowerCase(Locale.ROOT);
        if (containsAny(lower,
                "无转正", "不转正", "没有转正", "不提供转正", "不保证转正",
                "无留用", "不留用", "无留用机会", "不提供留用")) {
            return false;
        }
        if (containsAny(lower,
                "转正", "可留用", "留用机会", "实习期满", "转全职",
                "校招", "秋招", "应届", "毕业转正")) {
            return true;
        }
        // BOSS 常见校园招聘写法：27届、2027届、28届等。
        return Pattern.compile("(?:20)?\\d{2}届").matcher(lower).find();
    }

    static boolean isHrActiveAllowed(String activeText, List<String> whitelist) {
        if (whitelist == null || whitelist.isEmpty()) return true;
        if (activeText == null || activeText.isBlank()) return false;
        int activeDays = activeRecencyDays(activeText);
        if (activeDays >= 0) {
            int allowedDays = -1;
            for (String item : whitelist) {
                allowedDays = Math.max(allowedDays, activeWhitelistWindowDays(item));
            }
            if (allowedDays >= 0) return activeDays <= allowedDays;
        }
        for (String item : whitelist) {
            if (!item.isBlank() && activeText.contains(item)) return true;
        }
        return false;
    }

    static int activeRecencyDays(String activeText) {
        String text = safe(activeText);
        if (text.isBlank()) return -1;
        if (text.contains("刚刚") || text.contains("今日") || text.contains("在线")
                || text.contains("分钟前")) return 0;
        if (text.contains("昨日")) return 1;
        if (text.contains("本周")) return 7;
        if (text.contains("本月") || text.contains("30日内")) return 30;
        if (text.contains("近半年") || text.contains("半年前")) return 180;
        Matcher day = Pattern.compile("([0-9一二三四五六七八九十]+)[日天]内活跃").matcher(text);
        if (day.find()) return parseSmallNumber(day.group(1));
        Matcher week = Pattern.compile("([0-9一二三四五六七八九十]+)周内活跃").matcher(text);
        if (week.find()) return parseSmallNumber(week.group(1)) * 7;
        Matcher month = Pattern.compile("([0-9一二三四五六七八九十]+)月内活跃").matcher(text);
        if (month.find()) return parseSmallNumber(month.group(1)) * 30;
        return -1;
    }

    private static int activeWhitelistWindowDays(String whitelistItem) {
        String text = safe(whitelistItem);
        if (text.isBlank()) return -1;
        if (text.contains("不限")) return Integer.MAX_VALUE;
        if (text.contains("刚刚") || text.contains("今日") || text.contains("在线")) return 0;
        if (text.contains("昨日")) return 1;
        if (text.contains("本周")) return 7;
        if (text.contains("本月")) return 30;
        if (text.contains("近半年") || text.contains("半年前")) return 180;
        Matcher day = Pattern.compile("([0-9一二三四五六七八九十]+)[日天]内").matcher(text);
        if (day.find()) return parseSmallNumber(day.group(1));
        Matcher week = Pattern.compile("([0-9一二三四五六七八九十]+)周内").matcher(text);
        if (week.find()) return parseSmallNumber(week.group(1)) * 7;
        Matcher month = Pattern.compile("([0-9一二三四五六七八九十]+)月内").matcher(text);
        if (month.find()) return parseSmallNumber(month.group(1)) * 30;
        return -1;
    }

    private static int parseSmallNumber(String value) {
        String text = safe(value);
        if (text.matches("\\d+")) return Integer.parseInt(text);
        String digits = "零一二三四五六七八九";
        if ("十".equals(text)) return 10;
        if (text.startsWith("十") && text.length() == 2) {
            int ones = digits.indexOf(text.charAt(1));
            return 10 + Math.max(0, ones);
        }
        if (text.endsWith("十") && text.length() == 2) {
            int tens = digits.indexOf(text.charAt(0));
            return Math.max(0, tens) * 10;
        }
        if (text.length() == 3 && text.charAt(1) == '十') {
            int tens = digits.indexOf(text.charAt(0));
            int ones = digits.indexOf(text.charAt(2));
            return Math.max(0, tens) * 10 + Math.max(0, ones);
        }
        int index = digits.indexOf(text);
        return Math.max(0, index);
    }

    static boolean isExperienceAllowed(String requiredText, String selected) {
        String required = safe(requiredText);
        String target = safe(selected);
        if (target.isEmpty() || "不限".equals(target)) return true;
        if (required.isEmpty()) return false;
        if (required.contains("不限") || required.contains("无经验")
                || required.contains("无需经验")) {
            return true;
        }
        if ("在校生".equals(target)) {
            return required.contains("在校") || isInternshipSchedule(required);
        }
        if ("应届生".equals(target)) {
            return required.contains("应届") || required.contains("1年以内");
        }
        if ("1年以内".equals(target)) {
            return required.contains("1年以内") || required.contains("在校")
                    || required.contains("应届");
        }
        return required.contains(target);
    }

    private static boolean isInternshipSchedule(String required) {
        return required.contains("天/周") || required.contains("天／周")
                || required.contains("实习");
    }

    static boolean isDegreeAllowed(String requiredText, String selected) {
        String required = safe(requiredText);
        String target = safe(selected);
        if (target.isEmpty() || "不限".equals(target)) return true;
        if (required.isEmpty()) return false;
        if (required.contains("不限")) return true;
        return required.contains(target);
    }

    static String extractActiveStatus(String text) {
        if (text == null) return "";
        if (text.contains("今日回复")) return "今日活跃";
        if (text.contains("3日内回复")) return "3日内活跃";
        if (text.contains("本周回复")) return "本周活跃";
        if (text.contains("本月回复")) return "本月活跃";
        if (text.contains("刚刚回复")
                || Pattern.compile("\\d+\\s*分钟前回复").matcher(text).find()) {
            return "刚刚活跃";
        }
        for (String phrase : ACTIVE_PHRASES) {
            if (text.contains(phrase)) return phrase;
        }
        Matcher matcher = Pattern.compile("([0-9一二三四五六七八九十]+[天日周月]内活跃)").matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    static double[] parseSalaryToMonthlyK(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String text = raw.replace("·", " ").replace("•", " ")
                .replaceAll("\\d+薪", " ").trim();
        if (text.contains("面议") || text.equalsIgnoreCase("negotiable")) return null;

        boolean dayRate = text.contains("/天") || text.contains("/日") || text.contains("元/天")
                || text.contains("元/日");
        boolean monthRate = text.contains("/月") || text.toLowerCase(Locale.ROOT).contains("k");
        boolean wan = text.contains("万") || text.contains("萬");
        Matcher rangeMatcher = Pattern.compile(
                "(\\d+(?:\\.\\d+)?)\\s*[-~～—–－到至]\\s*(\\d+(?:\\.\\d+)?)").matcher(text);
        double low;
        double high;
        if (rangeMatcher.find()) {
            low = Double.parseDouble(rangeMatcher.group(1));
            high = Double.parseDouble(rangeMatcher.group(2));
        } else {
            Matcher single = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(text);
            if (!single.find()) return null;
            low = high = Double.parseDouble(single.group(1));
        }
        if (high < low) {
            double temp = low;
            low = high;
            high = temp;
        }
        if (dayRate) {
            return new double[]{low * 21.75 / 1000.0, high * 21.75 / 1000.0};
        }
        if (wan) {
            return new double[]{low * 10.0, high * 10.0};
        }
        if (monthRate || (low < 100 && high < 100)) {
            return new double[]{low, high};
        }
        return new double[]{low / 1000.0, high / 1000.0};
    }

    static boolean isSalaryClearlyOutside(String salary, int minK, int maxK) {
        String text = safe(salary);
        if (text.isEmpty() || text.contains("/天") || text.contains("/日")) return false;
        double[] range = parseSalaryToMonthlyK(text);
        if (range == null) return false;
        return !isMonthlySalaryAcceptable(range, minK, maxK);
    }

    static boolean isMonthlySalaryAcceptable(double[] range, int minK, int maxK) {
        if (range == null || range.length < 2) return false;
        double midpoint = (range[0] + range[1]) / 2.0;
        return midpoint >= minK - 0.05 && range[0] <= maxK + 0.05;
    }

    static boolean isDailyRate(String salary) {
        String text = safe(salary);
        return text.contains("/天") || text.contains("/日")
                || text.contains("元/天") || text.contains("元/日");
    }

    static boolean meetsMinimumDailyRate(String salary, int minimumYuanPerDay) {
        double[] range = parseSalaryToMonthlyK(salary);
        if (range == null) return false;
        double minimumMonthlyK = Math.max(0, minimumYuanPerDay) * 21.75 / 1000.0;
        return range[0] >= minimumMonthlyK - 0.05;
    }

    static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean containsAny(String text, List<String> terms) {
        if (text == null || terms == null) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (term != null && !term.isBlank()
                    && lower.contains(term.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String... terms) {
        if (text == null) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (lower.contains(term.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }
}

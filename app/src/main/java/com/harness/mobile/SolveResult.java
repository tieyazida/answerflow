package com.harness.mobile;

public class SolveResult {
    public int qnum;
    public String qtype = "单选";
    public String answer = "";
    public String calcCode = "";

    public static String normalizeType(String t) {
        if (t == null) return "单选";
        String s = t.trim();
        if (s.contains("已作答") || s.contains("已完成") || s.contains("无题")) return "已作答";
        if (s.contains("多")) return "多选";
        if (s.contains("简") || s.contains("问") || s.contains("主观") || s.contains("论述")
                || s.contains("计算") || s.contains("程序") || s.contains("填空")) return "简答";
        return "单选";
    }
}

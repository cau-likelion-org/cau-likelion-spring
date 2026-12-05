package com.example.cau_likelion_spring.recruitment.service;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * RFC 4180 CSV 작성 (노션 데이터베이스 CSV 가져오기·엑셀 호환).
 * - UTF-8 + BOM: 엑셀에서 한글이 깨지지 않게 하고, 노션은 BOM을 무시한다.
 * - 모든 칸을 큰따옴표로 감싸고 안의 큰따옴표는 두 번 쓴다 (장문 답변의 쉼표·줄바꿈·따옴표가 그대로 보존됨).
 * - 줄 끝은 CRLF. null은 빈칸.
 * 수식 주입(=, +, -, @로 시작) 방지 처리는 하지 않는다: 노션으로 옮기는 용도라 앞에 '를 붙이면 노션에 그대로 보이기 때문.
 */
final class CsvWriter {

    private static final String BOM = "﻿";
    private static final String LINE_END = "\r\n";

    private CsvWriter() {
    }

    static byte[] write(List<String> header, List<List<String>> rows) {
        StringBuilder csv = new StringBuilder(BOM);
        appendRow(csv, header);
        rows.forEach(row -> appendRow(csv, row));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendRow(StringBuilder csv, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                csv.append(',');
            }
            String cell = cells.get(i) == null ? "" : cells.get(i);
            csv.append('"').append(cell.replace("\"", "\"\"")).append('"');
        }
        csv.append(LINE_END);
    }
}

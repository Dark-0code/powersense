package com.powersense.mobile;

import java.nio.charset.StandardCharsets;
import java.util.*;
public final class ReadingParserTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError("Parser assertion failed"); }
    public static void main(String[] args) {
        List<String> lines=new ArrayList<>();
        ReadingParser parser=new ReadingParser();
        for(String chunk : new String[]{"0.", "09\r\n1.23\r", "\nERR:ADC_CLIP\n", "NaN\n", "9.99\n"}) {
            byte[] bytes=chunk.getBytes(StandardCharsets.US_ASCII);
            parser.accept(bytes,bytes.length,lines::add);
        }
        check(lines.equals(Arrays.asList("0.09","1.23","ERR:ADC_CLIP","NaN","9.99")));
        check(ReadingParser.current("0.09")==0.09);
        check(ReadingParser.current("ERR:ADC_CLIP")==null);
        check(ReadingParser.current("NaN")==null);
        check(ReadingParser.current("-1")==null);
        check(ReadingParser.current("1000")==null);
        byte[] oversized=("x".repeat(110)+"\n2.34\n").getBytes(StandardCharsets.US_ASCII);
        parser.accept(oversized,oversized.length,lines::add);
        check(lines.get(lines.size()-1).equals("2.34"));
        System.out.println("ReadingParser tests passed");
    }
}

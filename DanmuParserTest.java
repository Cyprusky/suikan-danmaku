package me.svepisode.floatdm;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Arrays;

public final class DanmuParserTest {
    static int tests;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("Test " + (tests+1));
        ++tests;
    }
    static ByteArrayInputStream bytes(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }
    static void invalid(byte[] b, boolean xml) {
        try {
            if (xml) DanmuParser.xml(new ByteArrayInputStream(b));
            else DanmuParser.segment(new ByteArrayInputStream(b));
            throw new AssertionError("Accepted invalid input");
        } catch (IOException expected) { ++tests; }
    }
    static void varint(ByteArrayOutputStream b, int x) {
        while ((x & ~127) != 0) { b.write(128 | (x & 127)); x >>>= 7; }
        b.write(x);
    }
    static void elem(ByteArrayOutputStream b, int ms, int mode, int color, String text) {
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        byte[] t = text.getBytes(StandardCharsets.UTF_8);
        a.write(58);varint(a,t.length);a.write(t,0,t.length);
        if (ms != 0) { a.write(16);varint(a,ms); }
        a.write(24);varint(a,mode);
        a.write(32);varint(a,25);
        a.write(40);varint(a,color);
        a.write(50);a.write(1);a.write('a');
        b.write(10);varint(b,a.size());b.write(a.toByteArray(),0,a.size());
    }
    public static void main(String[] args) throws Exception {
        String s="\ufeff<?xml version=\"1.0\" encoding=\"UTF-8\"?><i><chatid>50</chatid>"
                +"<d p='4.321,4,25,1193046,0,0,x,1'> 甲 &amp; 乙 </d>"
                +"<d p='0,5,18,0'><![CDATA[🍎]]></d><d p='0.02,1,25,16777215'>好\u202e！</d>"
                +"<d p='1,7,25,0'>script</d><d p='3,8,25,0'>script</d>"
                +"<d p='NaN,1,25,0'>bad</d><d p='3,1,25,0'>\u200b\ufeff</d>"
                +"<d p='bad'>bad</d><d p='0,1,25,0'>bad<x/>inner</d></i>";
        List<DanmuParser.Entry> x=DanmuParser.xml(bytes(s));
        check(x.size()==3);
        check(x.get(2).ms==4321 && x.get(2).color==0x123456 && x.get(2).mode==4);
        check(x.get(0).text.equals("🍎") && x.get(1).text.equals("好！") && x.get(2).text.equals("甲 & 乙"));
        invalid("<!DOCTYPE i [<!ENTITY e SYSTEM 'file:///invalid'>]><i>&e;</i>".getBytes("UTF-8"),true);
        invalid("<html/>".getBytes("UTF-8"),true);
        invalid("<i><d>".getBytes("UTF-8"),true);
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        b.write(new byte[]{16,1,29,0,0,0,0,33,0,0,0,0,0,0,0,0});
        elem(b,4321,4,0x123456," 甲 & 乙 ");
        elem(b,0,5,0,"🍎");elem(b,20,1,0xffffff,"好\u202e！");
        elem(b,100,8,0,"script");elem(b,300,1,0,"\u200b\n");
        char[] longText=new char[1200];Arrays.fill(longText,'A');
        elem(b,200,1,0,new String(longText));
        List<DanmuParser.Entry> p=DanmuParser.segment(new ByteArrayInputStream(b.toByteArray()));
        check(p.size()==x.size());
        for (int i=0;i<x.size();i++) {
            DanmuParser.Entry a=x.get(i),c=p.get(i);
            check(a.ms==c.ms && a.mode==c.mode && a.color==c.color && a.text.equals(c.text));
        }
        invalid(new byte[]{10,2,58,5},false);
        invalid(new byte[]{10,1,16,10,0},false);
        invalid(new byte[]{10,3,58,1,(byte)0xff},false);
        invalid(new byte[]{0},false);
        byte[] overflow=new byte[11]; Arrays.fill(overflow,(byte)0xff);invalid(overflow,false);
        byte[] tooMany=new byte[100002];for(int i=0;i<tooMany.length;i+=2)tooMany[i]=10;
        invalid(tooMany,false);
        invalid(new byte[8*1024*1024+1],true);
        System.out.println("DanmuParser checks passed: "+tests);
    }
}

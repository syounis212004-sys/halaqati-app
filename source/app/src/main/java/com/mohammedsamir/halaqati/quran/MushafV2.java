package com.mohammedsamir.halaqati.quran;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** New memorization records only. Input positions are stable indices within a word. */
public final class MushafV2 {
    private MushafV2() {}
    public enum Kind { WORD, LETTER, HARAKAH, ADDITION, PROMPT }
    public static final class Mark {
        public final int surah, ayah, word, page, position;
        public final Kind kind;
        public Mark(int surah, int ayah, int word, int page, Kind kind, int position) {
            if (surah<1 || surah>114 || ayah<1 || word<1 || page<1 || page>604 ||
                kind==null || position<0 || ((kind==Kind.LETTER || kind==Kind.HARAKAH) != (position>0)))
                throw new IllegalArgumentException("Invalid mark");
            this.surah=surah; this.ayah=ayah; this.word=word; this.page=page;
            this.kind=kind; this.position=position;
        }
        String key(int index) { return surah+":"+ayah+":"+index; }
    }
    public static final class Result {
        public final int quarters, prompts;
        public final boolean overLimit;
        public final double safety, points;
        private Result(int lines, int quarters, int prompts, boolean overLimit) {
            this.quarters=quarters; this.prompts=prompts; this.overLimit=overLimit;
            double units=quarters+(double) prompts;
            double raw=100.0-75.0*units/lines;
            safety=Math.round(Math.max(0,Math.min(raw,overLimit?69.9:100))*10+1e-9)/10.0;
            points=Math.round(Math.max(0,lines/15.0-units/16.0)*100+1e-9)/100.0;
        }
    }
    private static final class Word {
        final Mark anchor;
        final Set<String> details=new HashSet<>();
        boolean full, prompt;
        int quarters;
        Word(Mark mark) { anchor=mark; }
        void add(Mark m) {
            if (anchor.page!=m.page) throw new IllegalArgumentException("Inconsistent page");
            if (m.kind==Kind.WORD) full=true;
            else if (m.kind==Kind.PROMPT) prompt=true;
            else if (details.add(m.kind.name()+":"+m.position))
                quarters=Math.min(4,quarters+(m.kind==Kind.ADDITION?2:1));
        }
    }
    public static Result score(int lines, Mark... marks) {
        if (lines<1 || lines>9060) throw new IllegalArgumentException("Invalid line count");
        Map<String,Word> words=new HashMap<>();
        for (Mark mark:marks) {
            String key=mark.key(mark.word);
            Word word=words.get(key);
            if (word==null) { word=new Word(mark); words.put(key,word); }
            word.add(mark);
        }
        int[] errors=new int[605], hints=new int[605];
        int total=0, prompts=0;
        boolean over=false;
        for (Word word:words.values()) {
            Mark m=word.anchor;
            Word previous=words.get(m.key(m.word-1));
            boolean continued=word.full && previous!=null && previous.full;
            int q=word.full?4:word.quarters;
            if (!continued) total+=q;
            if (!continued || previous.anchor.page!=m.page) errors[m.page]+=q;
            if (q==0 && word.prompt) { prompts++; hints[m.page]++; }
            over |= errors[m.page]>4 || hints[m.page]>2;
        }
        int allowance=(lines+14)/15;
        return new Result(lines,total,prompts,over || total>4*allowance || prompts>2*allowance);
    }
}

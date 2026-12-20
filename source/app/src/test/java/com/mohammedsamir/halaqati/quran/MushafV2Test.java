package com.mohammedsamir.halaqati.quran;
import static com.mohammedsamir.halaqati.quran.MushafV2.*;
import static com.mohammedsamir.halaqati.quran.MushafV2.Kind.*;
public final class MushafV2Test {
    @org.junit.Test public void approvedWeights() { main(new String[0]); }
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static Mark m(int word, Kind kind, int position) { return new Mark(2,5,word,2,kind,position); }
    public static void main(String[] args) {
        Mark a=m(1,WORD,0), b=m(2,WORD,0), c=m(3,WORD,0);
        Mark h=m(1,HARAKAH,1), h2=m(1,HARAKAH,2), l=m(1,LETTER,1);
        Mark t=m(1,PROMPT,0), u=m(2,PROMPT,0), v=m(3,PROMPT,0);
        check(score(15,a,b,c).quarters==4);
        check(score(15,a,c).quarters==8);
        check(score(15,h,h2,l).quarters==3);
        check(score(15,h,h2,l,m(1,LETTER,2),m(1,LETTER,3)).quarters==4);
        check(score(15,h,h).quarters==1);
        check(score(15,a,l,t).quarters==4 && score(15,a,l,t).prompts==0);
        check(score(15,t,t).prompts==1);
        check(score(15,m(1,ADDITION,0)).quarters==2);
        check(score(15,t).safety==95 && score(15,t).points==0.94);
        check(score(15,h).safety==95 && score(15,h).points==0.94);
        check(!score(15,a,u,v).overLimit && score(15,a,u,v).safety==70);
        check(score(45,t,u,v).overLimit && score(45,t,u,v).safety==69.9);
        check(score(45,a,m(3,LETTER,1)).overLimit);
        check(score(15).safety==100);
        check(score(7,t).safety==89.3);
        check(score(30,a,new Mark(2,6,1,3,WORD,0)).quarters==8);
        System.out.println("16 scoring checks passed");
    }
}

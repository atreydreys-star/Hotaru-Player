package ru.vlad.valerioncinema;

public final class ResumePointCheck {
    public static void main(String[] args) {
        assert ResumePoint.choose(-1,0,-1,-1)==0;
        assert ResumePoint.choose(-1,50200,-1,-1)==50200;
        assert ResumePoint.choose(50100,50000,-1,-1)==50100;
        assert ResumePoint.choose(50100,22000,-1,-1)==22000;
        assert ResumePoint.choose(50100,0,-1,-1)==50100;
        assert ResumePoint.choose(50100,23000,23000,-1)==50100;
        assert ResumePoint.choose(50100,71000,-1,71594)==50100;
        assert ResumePoint.choose(50100,82000,23000,71594)==82000;
        assert ResumePoint.choose(0,80000,80000,120000)==0;
        assert !ResumePoint.nearEnd(0,0) && !ResumePoint.nearEnd(89999,100000);
        assert ResumePoint.nearEnd(90000,100000) && ResumePoint.nearEnd(101,101);
        assert ResumePoint.millis(-1)==0 && ResumePoint.millis(Long.MAX_VALUE)==Integer.MAX_VALUE;
        System.out.println("OK: local resume, stale and updated catalogue times, rewinds, completion and overflow");
    }
}

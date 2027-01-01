package dev.slopium.visibility;

final class WindowSection {
    private WindowSection() {}

    static boolean intersects(double a,double b,double u,double v,double ed,double eu,double ev) {
        if(Math.abs(ed)<.06 || a>ed+128 || b<ed-128) return false;
        if(ed>0) {
            if(a>=0) return false;
            b=Math.min(b,0);
        } else {
            if(b<=0) return false;
            a=Math.max(a,0);
        }
        double t0=ed/(ed-a), t1=ed/(ed-b);
        return overlaps(u,eu,t0,t1) && overlaps(v,ev,t0,t1);
    }

    private static boolean overlaps(double low,double eye,double a,double b) {
        double x=low-eye;
        return eye+Math.min(x*a,x*b)<=5.00001
            && eye+Math.max((x+15)*a,(x+15)*b)>=-4.00001;
    }
}

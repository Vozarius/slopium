package dev.slopium.visibility;

final class WindowMask {
    private WindowMask() {}
    static boolean contains(int[] rows, double left, double bottom, double right, double top) {
        double eps=1e-6;
        if (!(left>=-4+eps && bottom>=-4+eps && right<5-eps && top<5-eps
                && left<=right && bottom<=top)) return false;
        int from=(int)Math.floor(left-eps)+4, to=(int)Math.floor(right+eps)+4;
        int required=((2<<to)-1) & (-1<<from);
        for(int i=(int)Math.floor(bottom-eps)+4;i<=(int)Math.floor(top+eps)+4;i++)
            if((rows[i]&required)!=required) return false;
        return true;
    }
}

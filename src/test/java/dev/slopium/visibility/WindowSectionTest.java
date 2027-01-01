package dev.slopium.visibility;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WindowSectionTest {
    @Test void skippedSectionsHaveNoCandidateCentres() {
        var r=new Random(873);
        int skipped=0;
        for(int i=0;i<2000;i++) {
            double d=r.nextInt(301)-150,u=r.nextInt(121)-60,v=r.nextInt(121)-60;
            double ed=r.nextDouble()*24-12,eu=r.nextDouble()*16-8,ev=r.nextDouble()*16-8;
            if(WindowSection.intersects(d,d+15,u,v,ed,eu,ev)) continue;
            skipped++;
            for(int j=0;j<16;j++) {
                double depth=d+j;
                if(depth*ed>=0 || Math.abs(ed)<.06 || Math.abs(depth-ed)>128) continue;
                double t=ed/(ed-depth);
                for(int k=0;k<16;k++) for(int l=0;l<16;l++) {
                    double x=eu+(u+k-eu)*t, y=ev+(v+l-ev)*t;
                    assertFalse(x>=-4 && x<5 && y>=-4 && y<5);
                }
            }
        }
        assertTrue(skipped>500);
    }
}

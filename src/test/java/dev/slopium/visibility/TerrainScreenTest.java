package dev.slopium.visibility;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TerrainScreenTest {
    @Test void openingsAndNearbyGeometryStayVisible() {
        var full=new int[32];
        Arrays.fill(full,-1);
        var wall=new TerrainScreen(2,1);
        wall.fill(full,16,16,5);
        assertTrue(wall.hidden(-1,-1,50,1,1,51));
        assertFalse(wall.hidden(-1,-1,3,1,1,51));
        assertFalse(wall.hidden(-1,-1,-50,1,1,-49));
        full[16]&=~(1<<16);
        wall=new TerrainScreen(2,1);
        wall.fill(full,16,16,5);
        assertFalse(wall.hidden(-1,-1,50,1,1,51));
        assertFalse(wall.hidden(-150,-1,50,150,1,51));
    }

    @Test void rejectedCornersCrossSolidCells() {
        var random=new Random(42);
        int hidden=0;
        for(int axis:new int[]{0,2}) for(int sign:new int[]{-1,1}) {
            var wall=new TerrainScreen(axis,sign);
            int[] mask=new int[32];
            for(int i=0;i<32;i++) mask[i]=random.nextInt()|random.nextInt();
            wall.fill(mask,16.3,16.8,8.75);
            for(int n=0;n<10000;n++) {
                float a=random.nextInt(300)-150,y=random.nextInt(300)-150,d=sign*(30+random.nextInt(250));
                float x=axis==0?d:a,z=axis==0?a:d;
                if(!wall.hidden(x,y,z,x+3,y+3,z+3)) continue;
                hidden++;
                for(double u:new double[]{a,a+3}) for(double v:new double[]{y,y+3}) for(double depth:new double[]{d,d+3}) {
                    int i=(int)Math.floor(16.3+u*8.75/Math.abs(depth));
                    int j=(int)Math.floor(16.8+v*8.75/Math.abs(depth));
                    assertTrue(i>=0 && i<32 && j>=0 && j<32 && (mask[j]&(1<<i))!=0);
                }
            }
        }
        assertTrue(hidden>1000);
    }
}

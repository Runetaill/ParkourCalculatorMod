package de.legoshi.parkourcalc.core.route.hop;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HopPoolsTest {

    private static final double[] AREA = {0.0, 12.0, 0.0, 12.0};

    @Test(timeout = 5000L)
    public void theAreaBesideManyPoolsIsCutIntoFewPiecesThatDoNotOverlap() {
        List<double[]> pools = new ArrayList<double[]>();
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                pools.add(new double[]{1.0 + 2.0 * x, 2.0 + 2.0 * x, 1.0 + 2.0 * z, 2.0 + 2.0 * z});
            }
        }
        HopNode node = new HopNode(null, HopNode.Kind.START, 0.0, 0.0, false, null, null, new HopShade(AREA, 0.1));
        List<HopNode> pieces = HopTree.beside(node, pools);
        double free = 0.0;
        for (HopNode piece : pieces) {
            double[] box = piece.shade.box();
            free += (box[1] - box[0]) * (box[3] - box[2]);
            assertTrue(pools.stream().noneMatch(pool -> HopRects.over(pool, box)));
        }
        assertEquals(12.0 * 12.0 - 25.0, free, 1.0e-6);
        assertTrue(pieces.size() + " pieces", pieces.size() <= 4 * pools.size());
    }
}

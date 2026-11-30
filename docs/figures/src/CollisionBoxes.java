import ftcsim.cad.Geom3;
import ftcsim.cad.MeshFiles;
import ftcsim.cad.MeshMath;
import ftcsim.cad.MeshPart;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The collision-box figure's data: the two parts CadImportTest fits boxes to (aFramePartsBoxesHugItsBarAndLeg
 * and aSquarishPlatesBoxStaysWithinThePlate), built the same way, with the boxes MeshMath.fitBoxes gives them.
 * Prints JSON (meters; rotations row-major, columns along the box's axes); the volumes go to stderr.
 *
 * usage (from the repository root, after gradlew :engine:compileJava):
 *     java -cp engine/build/classes/java/main docs/figures/src/CollisionBoxes.java > docs/figures/src/collision-boxes.json
 */
public class CollisionBoxes {
    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        System.out.print("{\n\"frame\": " + dump("frame", frame()) + ",\n\"plate\": " + dump("plate", plate()) + "\n}\n");
    }

    /** A part made of boxes: each piece is {size, center, rotation}. */
    record Piece(double[] size, double[] center, double[] rotation) {}

    static String dump(String name, List<Piece> pieces) {
        List<float[]> pos = new ArrayList<>();
        List<int[]> idx = new ArrayList<>();
        double solid = 0;
        for (Piece p : pieces) {
            MeshFiles.Mesh m = MeshFiles.box(p.size[0], p.size[1], p.size[2]);
            pos.add(Geom3.apply(Geom3.transform(p.rotation, p.center), m.positions()));
            idx.add(m.indices());
            solid += p.size[0] * p.size[1] * p.size[2];
        }
        int nv = 0, ni = 0;
        for (float[] p : pos) nv += p.length;
        for (int[] i : idx) ni += i.length;
        float[] all = new float[nv];
        int[] ix = new int[ni];
        int vo = 0, io = 0;
        for (int k = 0; k < pos.size(); k++) {
            System.arraycopy(pos.get(k), 0, all, vo, pos.get(k).length);
            for (int j : idx.get(k)) ix[io++] = j + vo / 3;
            vo += pos.get(k).length;
        }
        List<MeshMath.Box> boxes = MeshMath.fitBoxes(new MeshPart(name, 0x808080, all, ix), 0.006);
        double volume = 0;
        List<String> b = new ArrayList<>(), p = new ArrayList<>();
        for (MeshMath.Box box : boxes) {
            volume += box.volume();
            b.add(json(box.size(), box.center(), box.rotation()));
        }
        for (Piece q : pieces) p.add(json(q.size, q.center, q.rotation));
        System.err.printf("%s: %d boxes, %.1f cm3 for a part of %.1f cm3 (%.2fx)%n", name, boxes.size(), volume * 1e6, solid * 1e6, volume / solid);
        return "{\"solid_m3\": " + solid + ", \"boxes_m3\": " + volume
                + ",\n \"pieces\": [\n  " + String.join(",\n  ", p) + "],\n \"boxes\": [\n  " + String.join(",\n  ", b) + "]}";
    }

    static String json(double[] size, double[] center, double[] rotation) {
        return "{\"size\": " + arr(size) + ", \"center\": " + arr(center) + ", \"rotation\": " + arr(rotation) + "}";
    }

    static String arr(double[] a) {
        StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < a.length; i++) s.append(i > 0 ? ", " : "").append(String.format("%.6f", a[i]));
        return s.append("]").toString();
    }

    /** A Γ-shaped arm frame: a 200 mm bar in 10 pieces across the top, a 190 mm leg leaning 20° down one side. */
    static List<Piece> frame() {
        List<Piece> pieces = new ArrayList<>();
        for (int k = 0; k < 10; k++) pieces.add(new Piece(new double[]{0.02, 0.06, 0.02}, new double[]{-0.09 + 0.02 * k, 0, 0.19}, Geom3.IDENTITY));
        pieces.add(new Piece(new double[]{0.024, 0.024, 0.19}, new double[]{-0.088, 0.02, 0.09},
                Geom3.axisAngle(new double[]{1, 0, 0}, Math.toRadians(20))));
        return pieces;
    }

    /** A 200 mm square plate with a rib across its diagonal. */
    static List<Piece> plate() {
        return List.of(new Piece(new double[]{0.2, 0.2, 0.005}, new double[]{0, 0, 0}, Geom3.IDENTITY),
                new Piece(new double[]{0.24, 0.02, 0.02}, new double[]{0, 0, 0.0125}, Geom3.axisAngle(new double[]{0, 0, 1}, Math.PI / 4)));
    }
}

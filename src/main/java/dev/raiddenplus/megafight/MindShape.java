package dev.raiddenplus.megafight;

/** The shapes and paths of the acts of ActsMind, shared by the server and the client. */
final class MindShape {
    private MindShape() {
    }

    private static double eased(double k) {
        k = Math.max(0, Math.min(1, k));
        return k * k * (3 - 2 * k);
    }

    static boolean gazed(double x, double z, double wayX, double wayZ) {
        double far = Math.hypot(x, z);
        return far <= GazeAct.FAR && (far < 0.5 || (x * wayX + z * wayZ) / far >= Math.cos(Math.toRadians(GazeAct.SIDE)));
    }

    static double lifted(double age) {
        if (age <= LiftAct.UP) return LiftAct.HIGH * eased(age / LiftAct.UP);
        if (age <= LiftAct.UP + LiftAct.HANGS) return LiftAct.HIGH;
        double k = Math.min(1, (age - LiftAct.UP - LiftAct.HANGS) / LiftAct.SLAM);
        return LiftAct.HIGH * (1 - k * k);
    }

    static boolean frozen(double x, double z, double wayX, double wayZ, double length, double half) {
        double along = x * wayX + z * wayZ;
        return along >= -half && along <= length + half && Math.abs(x * wayZ - z * wayX) <= FreezeAct.WIDE + half;
    }

    static final class Drift {
        double x, z, wayX, wayZ;
        final double speed, bends;
        int age, lasts;
        private final int fades;
        boolean past;

        Drift(double x, double z, double wayX, double wayZ, double speed, double bends, int lasts, int fades) {
            this.x = x;
            this.z = z;
            double n = Math.max(1.0E-6, Math.hypot(wayX, wayZ));
            this.wayX = wayX / n;
            this.wayZ = wayZ / n;
            this.speed = speed;
            this.bends = bends;
            this.lasts = lasts;
            this.fades = fades;
        }

        boolean step(double toX, double toZ) {
            double dx = toX - x;
            double dz = toZ - z;
            double far = Math.hypot(dx, dz);
            if (!past && bends > 0 && far > 0.05) {
                double round = Math.atan2(wayX * dz - wayZ * dx, wayX * dx + wayZ * dz);
                if (Math.abs(round) > Math.PI / 2 && far < 3) {
                    past = true;
                    lasts = Math.min(lasts, age + fades);
                } else {
                    double by = Math.max(-Math.toRadians(bends), Math.min(Math.toRadians(bends), round));
                    double c = Math.cos(by);
                    double s = Math.sin(by);
                    double nx = wayX * c - wayZ * s;
                    wayZ = wayX * s + wayZ * c;
                    wayX = nx;
                }
            }
            x += wayX * speed;
            z += wayZ * speed;
            return ++age < lasts;
        }
    }
}

package dev.raiddenplus.megafight;

// Making a new Vec3 for every piece would be a lot of garbage every frame
final class MutableVec {
    double x, y, z;

    MutableVec set(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        return this;
    }

    MutableVec set(MutableVec other) { return set(other.x, other.y, other.z); }
    MutableVec set(double[] values) { return set(values[0], values[1], values[2]); }
    MutableVec sub(MutableVec a, MutableVec b) { return set(a.x - b.x, a.y - b.y, a.z - b.z); }

    MutableVec cross(MutableVec a, MutableVec b) {
        return set(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
    }

    MutableVec combine(MutableVec a, double aScale, MutableVec b, double bScale) {
        return set(a.x * aScale + b.x * bScale, a.y * aScale + b.y * bScale, a.z * aScale + b.z * bScale);
    }

    MutableVec add(MutableVec other, double scale) {
        return set(x + other.x * scale, y + other.y * scale, z + other.z * scale);
    }

    MutableVec add(double[] other, double scale) {
        return set(x + other[0] * scale, y + other[1] * scale, z + other[2] * scale);
    }

    MutableVec addHorizontal(MutableVec other, double scale) {
        return set(x + other.x * scale, y, z + other.z * scale);
    }

    MutableVec mul(double factor) { return set(x * factor, y * factor, z * factor); }
    MutableVec div(double divisor) { return set(x / divisor, y / divisor, z / divisor); }
    double dot(MutableVec other) { return x * other.x + y * other.y + z * other.z; }
    double length() { return Math.sqrt(dot(this)); }

    MutableVec rotate(MutableVec axis, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double alongAxis = axis.dot(this) * (1 - cos);
        return set(x * cos + (axis.y * z - axis.z * y) * sin + axis.x * alongAxis,
                y * cos + (axis.z * x - axis.x * z) * sin + axis.y * alongAxis,
                z * cos + (axis.x * y - axis.y * x) * sin + axis.z * alongAxis);
    }
}

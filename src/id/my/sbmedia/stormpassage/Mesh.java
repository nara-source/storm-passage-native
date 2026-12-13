package id.my.sbmedia.stormpassage;

import android.content.Context;
import android.opengl.GLES30;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Mesh Yard biner "SPG1" dari assets/geo (lihat tools/export-geometry.mjs).
 * Atribut tetap: 0 posisi vec3 f32, 1 normal vec3 i8 ternormalisasi,
 * 2 albedo+roughness vec4 u8 ternormalisasi, 3 metalness f32 dari u8,
 * 4 lit f32 dari i16 (= lit*100, diskala di shader).
 */
public final class Mesh {
    private int vao = 0, vbo = 0, ibo = 0;
    public int indexCount = 0;
    public final String name;

    private Mesh(String name) { this.name = name; }

    public static Mesh load(Context ctx, String name) {
        try {
            byte[] bytes;
            try (InputStream in = ctx.getAssets().open("geo/" + name + ".spg")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                bytes = out.toByteArray();
            }
            return fromBytes(name, bytes);
        } catch (Exception e) {
            throw new RuntimeException("Gagal memuat mesh " + name, e);
        }
    }

    /** Mesh dari biner SPG1 di memori (mis. karang hasil generate). */
    public static Mesh fromBytes(String name, byte[] bytes) {
        Mesh mesh = new Mesh(name);
        try {
            ByteBuffer bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (bb.get(0) != 'S' || bb.get(1) != 'P' || bb.get(2) != 'G' || bb.get(3) != '1')
                throw new IllegalStateException("Format mesh tidak dikenal: " + name);
            int vertexCount = bb.getInt(4);
            mesh.indexCount = bb.getInt(8);
            int stride = 24;
            ByteBuffer verts = ByteBuffer.wrap(bytes, 12, vertexCount * stride)
                    .order(ByteOrder.LITTLE_ENDIAN);
            ByteBuffer indices = ByteBuffer.wrap(bytes, 12 + vertexCount * stride,
                    mesh.indexCount * 4).order(ByteOrder.LITTLE_ENDIAN);

            int[] ids = new int[1];
            GLES30.glGenVertexArrays(1, ids, 0);
            mesh.vao = ids[0];
            GLES30.glBindVertexArray(mesh.vao);

            GLES30.glGenBuffers(1, ids, 0);
            mesh.vbo = ids[0];
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.remaining(), verts,
                    GLES30.GL_STATIC_DRAW);

            GLES30.glGenBuffers(1, ids, 0);
            mesh.ibo = ids[0];
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.ibo);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.remaining(), indices,
                    GLES30.GL_STATIC_DRAW);

            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_BYTE, true, stride, 12);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_UNSIGNED_BYTE, true, stride, 16);
            GLES30.glEnableVertexAttribArray(3);
            GLES30.glVertexAttribPointer(3, 1, GLES30.GL_UNSIGNED_BYTE, true, stride, 20);
            GLES30.glEnableVertexAttribArray(4);
            GLES30.glVertexAttribPointer(4, 1, GLES30.GL_SHORT, false, stride, 22);

            GLES30.glBindVertexArray(0);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0);
        } catch (Exception e) {
            throw new RuntimeException("Gagal memuat mesh " + name, e);
        }
        return mesh;
    }

    public void draw() {
        if (vao == 0) return;
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount,
                GLES30.GL_UNSIGNED_INT, 0);
        GLES30.glBindVertexArray(0);
    }
}

package com.example.gyro_space;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Circle;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Array;
import java.util.Random;

public class GyroSpaceGame extends ApplicationAdapter {
    enum State { START, PLAY, GOAL }

    private OrthographicCamera cam;
    private ShapeRenderer shapes;
    private SpriteBatch batch;
    private BitmapFont font;

    private final float W = 800f, H = 480f;

    // Nave
    private float x, y, vx, vy;
    private float angle;              // rad
    private float maxSpeed = 360f;
    private float thrust   = 220f;    // empuje al tocar
    private float drag     = 0.985f;  // fricción (más alto = menos freno)

    // Giroscopio
    private boolean hasGyro = false;
    private float gyroBiasZ = 0f;     // sesgo (calibración) en rad/s
    private float lpfZ      = 0f;     // filtro paso-bajo
    private float gyroAlpha = 0.25f;  // 0..1 (más alto = reacciona más rápido)
    private float gyroGain  = 2.6f;   // ganancia final de giro (↑ = gira más)
    private float deadZ     = 0.02f;  // zona muerta en rad/s tras bias
    private int   lastRot   = -1;     // para resetear filtro si cambia orientación

    // Fallback con acelerómetro (por si no hay gyro)
    private float accelGain = 0.35f;  // ↑ para más giro con inclinación

    // Objetivos
    private Array<Circle> orbs;
    private int totalOrbs = 5;
    private float orbR = 10f;
    private Random rnd;

    private State state = State.START;
    private float time = 0f;

    @Override
    public void create() {
        cam = new OrthographicCamera(W, H);
        cam.position.set(W/2f, H/2f, 0);
        cam.update();

        shapes = new ShapeRenderer();
        batch  = new SpriteBatch();
        font   = new BitmapFont();

        rnd = new Random();
        resetWorld();

        hasGyro = Gdx.input.isPeripheralAvailable(Input.Peripheral.Gyroscope);
        Gdx.app.log("GyroSpace", "Gyro available: " + hasGyro);
    }

    private void resetWorld() {
        x = W/2f; y = H/2f; vx = 0; vy = 0;
        angle = MathUtils.PI/2f; // hacia arriba
        buildOrbs();
        time = 0f;
        // al reiniciar, no tocar bias; el usuario puede recalibrar con 2 dedos
    }

    private void buildOrbs() {
        orbs = new Array<>();
        for (int i = 0; i < totalOrbs; i++) {
            float ox, oy;
            do {
                ox = 60 + rnd.nextFloat() * (W - 120);
                oy = 60 + rnd.nextFloat() * (H - 120);
            } while (Math.abs(ox - W/2f) + Math.abs(oy - H/2f) < 140);
            orbs.add(new Circle(ox, oy, orbR));
        }
    }

    /** Recalibra el sesgo del giroscopio (mantén quieto y toca con 2 dedos). */
    private void calibrateGyroBias() {
        // Promediamos unas lecturas rápidas en ~1 frame (suficiente para bias simple)
        float z = 0f;
        final int N = 16;
        for (int i = 0; i < N; i++) z += Gdx.input.getGyroscopeZ();
        gyroBiasZ = z / N;
        lpfZ = 0f; // reinicia filtro
    }

    @Override
    public void render() {
        float dt = Math.min(Gdx.graphics.getDeltaTime(), 1f/45f); // clamp
        update(dt);

        Gdx.gl.glClearColor(0.03f, 0.04f, 0.08f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        shapes.setProjectionMatrix(cam.combined);
        batch.setProjectionMatrix(cam.combined);

        shapes.begin(ShapeRenderer.ShapeType.Filled);

        // Estrellitas
        shapes.setColor(new Color(1f, 1f, 1f, 0.25f));
        for (int i = 0; i < 80; i++) {
            float sx = (i * 97 % (int)W);
            float sy = (i * 53 % (int)H);
            shapes.circle(sx, sy, 1.2f, 8);
        }

        // Orbes
        shapes.setColor(Color.CYAN);
        for (Circle c : orbs) shapes.circle(c.x, c.y, c.radius, 18);

        // Nave
        shapes.setColor(Color.WHITE);
        drawShip(x, y, angle, 18, 10);

        // Llama si hay toque
        if (state == State.PLAY && Gdx.input.isTouched()) {
            shapes.setColor(Color.ORANGE);
            float bx = x - MathUtils.cos(angle) * 16f;
            float by = y - MathUtils.sin(angle) * 16f;
            shapes.triangle(
                bx, by,
                bx + MathUtils.cos(angle + 2.6f) * 10f, by + MathUtils.sin(angle + 2.6f) * 10f,
                bx + MathUtils.cos(angle - 2.6f) * 10f, by + MathUtils.sin(angle - 2.6f) * 10f
            );
        }

        shapes.end();

        // HUD
        batch.begin();
        font.setColor(Color.WHITE);
        switch (state) {
            case START:
                font.draw(batch, "GYRO SPACE DRIFT", W*0.39f, H*0.62f);
                font.draw(batch, hasGyro ?
                        "Twist para rotar (gyro). Mantén pulsado para impulsar." :
                        "Sin gyro: rotacion por inclinacion. Mantén pulsado para impulsar.",
                    W*0.20f, H*0.52f);
                font.draw(batch, "Toca para comenzar (2 dedos = recalibrar bias)", W*0.23f, H*0.44f);
                break;
            case PLAY:
                font.draw(batch, "Orbes: " + (totalOrbs - orbs.size) + "/" + totalOrbs, 18, H - 20);
                font.draw(batch, String.format("Tiempo: %.1f s", time), W - 150, H - 20);
                font.draw(batch, "2 dedos = recalibrar", W*0.42f, 22);
                break;
            case GOAL:
                font.draw(batch, String.format("¡Listo! Tiempo: %.1f s", time), W*0.40f, H*0.58f);
                font.draw(batch, "Toca para reiniciar", W*0.42f, H*0.50f);
                break;
        }
        batch.end();
    }

    private void update(float dt) {
        if (state == State.START) {
            if (Gdx.input.isTouched(0) && Gdx.input.isTouched(1)) calibrateGyroBias();
            if (Gdx.input.justTouched()) {
                resetWorld();
                state = State.PLAY;
            }
            return;
        }
        if (state == State.GOAL) {
            if (Gdx.input.justTouched()) {
                resetWorld();
                state = State.START;
            }
            return;
        }

        time += dt;

        // Recalibrar bias en cualquier momento con dos dedos
        if (Gdx.input.isTouched(0) && Gdx.input.isTouched(1)) {
            calibrateGyroBias();
        }

        // Rotación
        float yawRate; // rad/s
        if (hasGyro) {
            // Lectura cruda
            float gz = Gdx.input.getGyroscopeZ(); // rad/s, eje Z (perp. a pantalla)
            // Compensa sesgo
            gz -= gyroBiasZ;
            // Zona muerta para ruido
            if (Math.abs(gz) < deadZ) gz = 0f;
            // Filtro y ganancia
            lpfZ += gyroAlpha * (gz - lpfZ);
            // Signo negativo para que “twist a la derecha” rote a la derecha
            yawRate = -lpfZ * gyroGain;
        } else {
            // Fallback: usa inclinacion para simular yaw
            float ax = Gdx.input.getAccelerometerX();
            float ay = Gdx.input.getAccelerometerY();
            int rot = Gdx.input.getRotation(); // 0/90/180/270
            float tiltX;
            if (rot == 90) tiltX = ay;
            else if (rot == 270) tiltX = -ay;
            else if (rot == 180) tiltX = ax;
            else tiltX = -ax;
            // Normaliza a g y aplica ganancia
            yawRate = (tiltX / 9.81f) * accelGain;
        }

        // Reinicia filtro si cambió orientación física
        int rotNow = Gdx.input.getRotation();
        if (lastRot < 0 || rotNow != lastRot) {
            lpfZ = 0f;
            lastRot = rotNow;
        }

        angle += yawRate * dt;
        // Normaliza ángulo a [-pi, pi] para evitar overflow
        angle = (float)Math.atan2(Math.sin(angle), Math.cos(angle));

        // Empuje con toque
        if (Gdx.input.isTouched()) {
            vx += MathUtils.cos(angle) * thrust * dt;
            vy += MathUtils.sin(angle) * thrust * dt;
        }

        // Limitar velocidad y fricción
        float spd = (float)Math.sqrt(vx*vx + vy*vy);
        if (spd > maxSpeed) {
            float k = maxSpeed / spd;
            vx *= k; vy *= k;
        }
        vx *= drag;
        vy *= drag;

        // Integrar posición
        x += vx * dt;
        y += vy * dt;

        // Wrap de pantalla
        if (x < 0) x += W; else if (x > W) x -= W;
        if (y < 0) y += H; else if (y > H) y -= H;

        // Colisión con orbes
        for (int i = orbs.size - 1; i >= 0; i--) {
            Circle c = orbs.get(i);
            float dx = x - c.x, dy = y - c.y;
            if (dx*dx + dy*dy <= (orbR + 12f)*(orbR + 12f)) {
                orbs.removeIndex(i);
            }
        }

        if (orbs.size == 0) state = State.GOAL;
    }

    private void drawShip(float cx, float cy, float ang, float len, float base) {
        float noseX = cx + MathUtils.cos(ang) * (len + 4);
        float noseY = cy + MathUtils.sin(ang) * (len + 4);
        float leftX = cx + MathUtils.cos(ang + 2.5f) * base;
        float leftY = cy + MathUtils.sin(ang + 2.5f) * base;
        float rightX = cx + MathUtils.cos(ang - 2.5f) * base;
        float rightY = cy + MathUtils.sin(ang - 2.5f) * base;
        shapes.triangle(noseX, noseY, leftX, leftY, rightX, rightY);
    }

    @Override
    public void dispose() {
        shapes.dispose();
        batch.dispose();
        font.dispose();
    }
}

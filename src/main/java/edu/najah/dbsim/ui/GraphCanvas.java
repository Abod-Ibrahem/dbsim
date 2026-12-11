package edu.najah.dbsim.ui;

import edu.najah.dbsim.engine.EngineState;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.geometry.Point2D;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/** Draws who waits for whom. A deadlock is red, and stays until the end of the run. */
class GraphCanvas extends Canvas {

    record Arrow(String from, String to, String item, boolean inDeadlock) {
    }

    private static final double RADIUS = 24;
    private static final double CAPTION = 26;
    private static final Color RED = Color.web("#c62828");
    private static final Color GREY = Color.web("#5b6472");

    private EngineState state;

    GraphCanvas() {
        widthProperty().addListener(o -> draw());
        heightProperty().addListener(o -> draw());
    }

    void show(EngineState newState) {
        state = newState;
        draw();
    }

    /** Lets the window become smaller again. */
    @Override
    public double minWidth(double height) {
        return 0;
    }

    @Override
    public double minHeight(double width) {
        return 0;
    }

    @Override
    public double prefWidth(double height) {
        return 0;
    }

    @Override
    public double prefHeight(double width) {
        return 0;
    }

    private void draw() {
        GraphicsContext g = getGraphicsContext2D();
        g.clearRect(0, 0, getWidth(), getHeight());
        if (state == null || getWidth() < 100 || getHeight() < 100) {
            return;
        }
        EngineState.Deadlock deadlock = lastDeadlock(state);
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        Map<String, Point2D> places = places();
        List<Arrow> arrows = arrows(state);
        arrows.forEach(arrow -> drawArrow(g, arrow, places));
        for (EngineState.Txn txn : state.transactions()) {
            drawTransaction(g, txn, places.get(txn.label()), deadlock);
        }
        g.setFill(deadlock == null ? GREY : RED);
        g.setFont(Font.font("System", FontWeight.BOLD, 12));
        g.fillText(caption(state, arrows), getWidth() / 2, getHeight() - CAPTION / 2, getWidth() - 16);
    }

    private static EngineState.Deadlock lastDeadlock(EngineState state) {
        return state.deadlocks().isEmpty() ? null : state.deadlocks().getLast();
    }

    /** The text under the drawing. */
    static String caption(EngineState state, List<Arrow> arrows) {
        EngineState.Deadlock deadlock = lastDeadlock(state);
        if (deadlock != null) {
            return "Deadlock in step " + deadlock.step() + ": " + String.join(" → ", deadlock.cycle()) + " → "
                    + deadlock.cycle().getFirst() + ". " + deadlock.victim() + " was aborted.";
        }
        return arrows.isEmpty() ? "No transaction is waiting." : "An arrow means \"waits for\".";
    }

    /** The transactions stand in a circle, from left to right for two of them. */
    private Map<String, Point2D> places() {
        Map<String, Point2D> places = new LinkedHashMap<>();
        double centerX = getWidth() / 2;
        double centerY = (getHeight() - CAPTION) / 2 - 6;
        double radiusX = Math.max(10, Math.min(centerX - RADIUS - 30, 170));
        double radiusY = Math.max(10, Math.min(centerY - RADIUS - 8, 120));
        int count = state.transactions().size();
        for (int i = 0; i < count; i++) {
            double angle = count == 2 ? Math.PI * (1 + i) : 2 * Math.PI * i / count - Math.PI / 2;
            places.put(state.transactions().get(i).label(), count == 1 ? new Point2D(centerX, centerY)
                    : new Point2D(centerX + radiusX * Math.cos(angle), centerY + radiusY * Math.sin(angle)));
        }
        return places;
    }

    /** The waits of this moment, and the waits that made the last deadlock. */
    static List<Arrow> arrows(EngineState state) {
        EngineState.Deadlock deadlock = lastDeadlock(state);
        List<Arrow> arrows = new ArrayList<>();
        for (EngineState.WaitEdge edge : state.waitEdges()) {
            boolean inDeadlock = deadlock != null && inCycle(deadlock.cycle(), edge)
                    && edge.detectedStep() <= deadlock.step()
                    && (edge.resolvedStep() == null || edge.resolvedStep() >= deadlock.step());
            if (inDeadlock || edge.resolvedStep() == null) {
                arrows.add(new Arrow(edge.waiter(), edge.holder(), edge.item(), inDeadlock));
            }
        }
        return arrows;
    }

    private static boolean inCycle(List<String> cycle, EngineState.WaitEdge edge) {
        int index = cycle.indexOf(edge.waiter());
        return index >= 0 && cycle.get((index + 1) % cycle.size()).equals(edge.holder());
    }

    private static void drawArrow(GraphicsContext g, Arrow arrow, Map<String, Point2D> places) {
        Point2D from = places.get(arrow.from());
        Point2D to = places.get(arrow.to());
        Point2D direction = to.subtract(from).normalize();
        // Moved to the side, so that arrows in both directions do not lie on each other.
        Point2D side = new Point2D(-direction.getY(), direction.getX()).multiply(9);
        Point2D start = from.add(direction.multiply(RADIUS)).add(side);
        Point2D end = to.subtract(direction.multiply(RADIUS + 2)).add(side);
        g.setStroke(arrow.inDeadlock() ? RED : GREY);
        g.setFill(arrow.inDeadlock() ? RED : GREY);
        g.setLineWidth(arrow.inDeadlock() ? 3 : 2);
        g.strokeLine(start.getX(), start.getY(), end.getX(), end.getY());
        Point2D base = end.subtract(direction.multiply(11));
        Point2D wing = new Point2D(-direction.getY(), direction.getX()).multiply(6);
        g.fillPolygon(new double[] {end.getX(), base.getX() + wing.getX(), base.getX() - wing.getX()},
                new double[] {end.getY(), base.getY() + wing.getY(), base.getY() - wing.getY()}, 3);
        Point2D label = start.midpoint(end).add(side.multiply(1.4));
        g.setFont(Font.font("System", FontWeight.BOLD, 13));
        g.fillText(arrow.item(), label.getX(), label.getY());
    }

    private static void drawTransaction(GraphicsContext g, EngineState.Txn txn, Point2D place,
                                        EngineState.Deadlock deadlock) {
        boolean victim = deadlock != null && deadlock.victim().equals(txn.label());
        Color color = switch (txn.status()) {
            case ACTIVE -> Color.web("#2f5597");
            case BLOCKED -> Color.web("#b26a00");
            case COMMITTED -> Color.web("#2e7d32");
            case ABORTED -> victim ? RED : GREY;
        };
        double x = place.getX() - RADIUS;
        double y = place.getY() - RADIUS;
        g.setFill(Color.WHITE);
        g.fillOval(x, y, 2 * RADIUS, 2 * RADIUS);
        g.setStroke(color);
        g.setLineWidth(3);
        g.strokeOval(x, y, 2 * RADIUS, 2 * RADIUS);
        g.setFill(color);
        g.setFont(Font.font("System", FontWeight.BOLD, 14));
        g.fillText(txn.label(), place.getX(), place.getY());
        g.setFont(Font.font("System", 11));
        g.fillText(status(txn), place.getX(), place.getY() + RADIUS + 10);
        if (txn.abortReason() != null) {
            g.fillText(txn.abortReason(), place.getX(), place.getY() + RADIUS + 24);
        }
    }

    /** Written under the circle, so that the colour is not the only sign. The reason of an abort is below it. */
    static String status(EngineState.Txn txn) {
        String status = txn.status().name().toLowerCase();
        return txn.status() == TxnStatus.ABORTED ? "✕ " + status : status;
    }
}

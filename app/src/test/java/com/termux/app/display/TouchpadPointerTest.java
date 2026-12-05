package com.termux.app.display;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TouchpadPointerTest {

    @Test
    public void absoluteMousePositionScalesToDisplayAndClampsAtEdges() {
        TouchpadPointer pointer = new TouchpadPointer();
        pointer.setBounds(201, 101, 2);

        assertTrue(pointer.moveTo(0.25f, 0.75f, 100));
        assertEquals(50, pointer.getX(), 0);
        assertEquals(75, pointer.getY(), 0);
        assertTrue(pointer.isVisible(100));

        pointer.moveTo(1.1f, -0.1f, 200);
        assertEquals(200, pointer.getX(), 0);
        assertEquals(0, pointer.getY(), 0);
    }

    @Test
    public void centersOnFirstLayoutAndClampsAtEveryEdge() {
        TouchpadPointer pointer = new TouchpadPointer();
        pointer.setBounds(101, 81, 2);
        assertEquals(50, pointer.getX(), 0);
        assertEquals(40, pointer.getY(), 0);

        pointer.move(1000, -1000, 16, 10);
        assertEquals(100, pointer.getX(), 0);
        assertEquals(0, pointer.getY(), 0);

        pointer.move(-1000, 1000, 16, 20);
        assertEquals(0, pointer.getX(), 0);
        assertEquals(80, pointer.getY(), 0);

        pointer.setBounds(41, 31, 2);
        assertEquals(0, pointer.getX(), 0);
        assertEquals(30, pointer.getY(), 0);
    }

    @Test
    public void fasterMotionHasMildBoundedAcceleration() {
        TouchpadPointer slow = new TouchpadPointer();
        TouchpadPointer fast = new TouchpadPointer();
        slow.setBounds(201, 201, 2);
        fast.setBounds(201, 201, 2);

        slow.move(10, 0, 100, 100);
        fast.move(10, 0, 0, 100);

        assertTrue(slow.getX() >= 120);
        assertTrue(fast.getX() > slow.getX());
        assertTrue(fast.getX() <= 130);
        assertEquals(100, fast.getY(), 0);
    }

    @Test
    public void movementExtendsVisibilityAndHideKeepsPosition() {
        TouchpadPointer pointer = new TouchpadPointer();
        pointer.setBounds(101, 101, 1);
        assertFalse(pointer.isVisible(100));

        pointer.move(5, 0, 16, 100);
        assertTrue(pointer.isVisible(3099));
        pointer.move(0, 0, 16, 3099);
        assertFalse(pointer.isVisible(3100));

        pointer.move(5, 0, 16, 3200);
        assertTrue(pointer.isVisible(6199));
        pointer.move(5, 0, 16, 6199);
        assertTrue(pointer.isVisible(6200));
        assertFalse(pointer.isVisible(9199));

        float x = pointer.getX();
        pointer.hide();
        assertFalse(pointer.isVisible(6200));
        assertEquals(x, pointer.getX(), 0);
    }
}

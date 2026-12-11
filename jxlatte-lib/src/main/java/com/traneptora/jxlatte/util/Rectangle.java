package com.traneptora.jxlatte.util;

import java.util.Objects;

public class Rectangle
{
    public Point origin;
    public Dimension size;

    public Rectangle()
    {
        this(0, 0, 0, 0);
    }

    public Rectangle(int y, int x, int height, int width)
    {
        this.origin = new Point(y, x);
        this.size = new Dimension(height, width);
    }

    public Rectangle(Point origin, Dimension size)
    {
        this(origin.y, origin.x, size.height, size.width);
    }

    public Rectangle(Rectangle r)
    {
        this(r.origin, r.size);
    }

    public Rectangle(Dimension size)
    {
        this(0, 0, size.height, size.width);
    }

    public Point computeLowerCorner()
    {
        return new Point(this.origin.y + this.size.height, this.origin.x + this.size.width);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.origin, this.size);
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj) {
            return true;
        }
        if ((obj == null) || (this.getClass() != obj.getClass())) {
            return false;
        }
        Rectangle other = (Rectangle)obj;
        return Objects.equals(this.origin, other.origin) && Objects.equals(this.size, other.size);
    }

    @Override
    public String toString()
    {
        return String.format("Rect(origin=%s, size=%s)", this.origin, this.size);
    }
}

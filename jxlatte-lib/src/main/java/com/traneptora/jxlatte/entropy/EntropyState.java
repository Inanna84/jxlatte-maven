package com.traneptora.jxlatte.entropy;

import java.util.Objects;

public class EntropyState
{
    private int state;
    private boolean hasState;

    public EntropyState()
    {
        this.hasState = false;
    }

    public boolean hasState()
    {
        return this.hasState;
    }

    public int getState()
    {
        if (this.hasState) {
            return this.state;
        }
        throw new IllegalStateException("ANS state has not been initialized");
    }

    public void setState(int state)
    {
        this.state = state;
        this.hasState = true;
    }

    public void reset()
    {
        this.hasState = false;
    }

    @Override
    public String toString()
    {
        if (!this.hasState) {
            return "EntropyState [hasState=false]";
        } else {
            return String.format("EntropyState [hasState=true, state=0x%x]", this.state);
        }
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.state, this.hasState);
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
        EntropyState other = (EntropyState)obj;
        return this.state == other.state && this.hasState == other.hasState;
    }
}

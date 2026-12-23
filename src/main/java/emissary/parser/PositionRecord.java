package emissary.parser;

import jakarta.annotation.Nullable;

/**
 * Record offset and length of something in an array
 */
public record PositionRecord(long position, long length) {

    /**
     * Take an array of two ints for start and length
     *
     * @param posAndLen Position at 0 and Length at 1
     */
    public PositionRecord(@Nullable long[] posAndLen) {
        this(posAndLen != null && posAndLen.length == 2 ? posAndLen[0] : 0L,
                posAndLen != null && posAndLen.length == 2 ? posAndLen[1] : 0L);
    }

    /**
     * Starting position of data
     *
     * @return a long with the position
     */
    public long getPosition() {
        return position;
    }

    /**
     * Length of data
     *
     * @return a long with the length
     */
    public long getLength() {
        return length;
    }

    /**
     * Pseudo property
     *
     * @return a long that is position + length
     */
    public long getEnd() {
        return position + length;
    }

    @Override
    public String toString() {
        return "{" + position + "/" + length + "}";
    }
}

package org.morendo.rete;

/**
 * Thrown when eval or batch nests deeper than {@link Rete#SOURCE_LIMIT}. It ends every level: a
 * batch, which reports an error and goes on with its file, lets this one through.
 */
public final class SourceNestingException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public SourceNestingException(String message) {
        super(message);
    }
}

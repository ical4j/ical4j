package net.fortuna.ical4j.model;

import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.EncoderException;
import org.apache.commons.codec.StringDecoder;
import org.apache.commons.codec.StringEncoder;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Support for encoding/decoding property values that include quotes, newlines, and escape characters.
 */
public class PropertyCodec implements StringEncoder, StringDecoder {

    public static final PropertyCodec INSTANCE = new PropertyCodec();

    private static final String ENCODED_NEWLINE = "\\\\n";

    private static final String ENCODED_BACKSLASH = "\\\\\\\\";


    // matches an unencoded backslash character..
    private static final Pattern BACKSLASH_EX = Pattern.compile("\\\\");

    // matches an unencoded line break in any form (CRLF, bare CR or bare LF), as a bare CR
    // cannot be represented in a TEXT value and would otherwise terminate the content line..
    private static final Pattern NEWLINE_EX = Pattern.compile("\r\n|\r|\n");

    // matches an unencoded special character..
    private static final Pattern SPECIALCHAR_EX = Pattern.compile("([,;])");

    // matches an encoded backslash, newline (\n or \N, RFC 5545 3.3.11) or special character. Decoding all of them
    // in a single pass ensures an encoded backslash is never treated as the start of another escape sequence..
    private static final Pattern ENCODED_EX = Pattern.compile("\\\\([\\\\nN,;\"])");

    @Override
    public String decode(String source) throws DecoderException {
        if (source != null) {
            // note: Matcher.replaceAll(Function) and the StringBuilder variants of appendReplacement are Java 9+
            // and not available on Android < 9, so use the Java 8 StringBuffer API..
            Matcher m = ENCODED_EX.matcher(source);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                m.appendReplacement(sb, "n".equalsIgnoreCase(m.group(1))
                        ? "\n" : Matcher.quoteReplacement(m.group(1)));
            }
            m.appendTail(sb);
            return sb.toString();
        } else {
            throw new DecoderException("Input cannot be null");
        }
    }

    @Override
    public Object decode(Object source) throws DecoderException {
        if (source != null) {
            return decode(source.toString());
        } else {
            throw new DecoderException("Input cannot be null");
        }
    }

    @Override
    public String encode(String source) throws EncoderException {
        if (source != null) {
            // order is significant here as we don't want to double-encode backslash..
            return SPECIALCHAR_EX.matcher(
                    NEWLINE_EX.matcher(
                            BACKSLASH_EX.matcher(source).replaceAll(ENCODED_BACKSLASH)
                    ).replaceAll(ENCODED_NEWLINE)
            ).replaceAll("\\\\$1");
        } else {
            throw new EncoderException("Input cannot be null");
        }
    }

    @Override
    public Object encode(Object source) throws EncoderException {
        if (source != null) {
            return encode(source.toString());
        } else {
            throw new EncoderException("Input cannot be null");
        }
    }

    /**
     * Encodes line breaks only, for values that are not otherwise escaped. A line break would terminate
     * the content line whatever the value type.
     *
     * @param source a property value
     * @return the value with line breaks encoded and all other characters unchanged
     */
    String encodeLineBreaks(String source) {
        return NEWLINE_EX.matcher(source).replaceAll(ENCODED_NEWLINE);
    }
}

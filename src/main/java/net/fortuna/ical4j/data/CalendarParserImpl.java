/**
 * Copyright (c) 2012, Ben Fortuna
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  o Redistributions of source code must retain the above copyright
 * notice, this list of conditions and the following disclaimer.
 *
 *  o Redistributions in binary form must reproduce the above copyright
 * notice, this list of conditions and the following disclaimer in the
 * documentation and/or other materials provided with the distribution.
 *
 *  o Neither the name of Ben Fortuna nor the names of any other contributors
 * may be used to endorse or promote products derived from this software
 * without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.fortuna.ical4j.data;

import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.Component;
import net.fortuna.ical4j.util.CompatibilityHints;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;

/**
 * <pre>
 * $Id$
 *
 *  Created [Nov 5, 2004]
 * </pre>
 * <p/>
 * The default implementation of a calendar parser.
 *
 * @author Ben Fortuna
 */
public class CalendarParserImpl implements CalendarParser {

    /**
     * The default charset for an iCalendar object is UTF-8 - RFC5545 section 3.1.4.
     */
    private static final Charset DEFAULT_CHARSET = StandardCharsets.UTF_8;

	private static final int IGNORE_BEGINNING_NON_WORD_COUNT = 10;
	
    private static final int WORD_CHAR_START = 32;

    private static final int WORD_CHAR_END = 255;

    private static final int WHITESPACE_CHAR_START = 0;

    private static final int WHITESPACE_CHAR_END = 20;

    private static final String UNEXPECTED_TOKEN_MESSAGE = "Expected [{0}], read [{1}]";

    /**
     * A byte order mark as read by the tokeniser: decoded as UTF-8, and as the single byte charsets that decode
     * its bytes to word characters (ISO-8859-1 and windows-1252, windows-1250, windows-1251, windows-1253 and
     * ISO-8859-7, ISO-8859-2, and IBM850 and IBM852).
     */
    private static final String[] BYTE_ORDER_MARKS = {"\uFEFF", "\u00EF\u00BB\u00BF", "\u010F\u00BB\u017C",
            "\u043F\u00BB\u0457", "\u03BF\u00BB\u038F", "\u010F\u0165\u017C", "\u00B4\u2557\u2510"};

    private final Logger log = LoggerFactory.getLogger(CalendarParserImpl.class);

    private final ComponentListParser componentListParser = new ComponentListParser();

    private final ComponentParser componentParser = new ComponentParser();

    private final PropertyListParser propertyListParser = new PropertyListParser();

    private final PropertyParser propertyParser = new PropertyParser();

    private final ParameterListParser paramListParser = new ParameterListParser();

    private final ParameterParser paramParser = new ParameterParser();

    private final boolean absorbWhitespaceEnabled;

    public CalendarParserImpl() {
        this(CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING));
    }

    public CalendarParserImpl(boolean absorbWhitespaceEnabled) {
        this.absorbWhitespaceEnabled = absorbWhitespaceEnabled;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void parse(final InputStream in, final ContentHandler handler)
            throws IOException, ParserException {
        parse(new InputStreamReader(in, DEFAULT_CHARSET), handler);
    }

    /**
     * Parses an iCalendar VCALENDAR from the specified stream tokeniser.
     * 
     * @param tokeniser
     * @param in
     * @param handler
     * @throws IOException
     * @throws URISyntaxException
     * @throws ParserException
     */
    private void parseCalendar(final StreamTokenizer tokeniser, Reader in,
            final ContentHandler handler) throws IOException,
            URISyntaxException, ParserException {

        assertToken(tokeniser, in, ':');

        assertToken(tokeniser, in, Calendar.VCALENDAR, true, false);

        assertToken(tokeniser, in, StreamTokenizer.TT_EOL);

        handler.startCalendar();

        absorbWhitespace(tokeniser, in);

        // parse calendar properties..
        propertyListParser.parse(tokeniser, in, handler);

        // parse components..
        componentListParser.parse(tokeniser, in, handler);

        // END:VCALENDAR
        // assertToken(tokeniser,Calendar.END);

        assertToken(tokeniser, in, ':');

        assertToken(tokeniser, in, Calendar.VCALENDAR, true, false);

        handler.endCalendar();
    }
    /**
     * {@inheritDoc}
     */
    @Override
    public final void parse(final Reader in, final ContentHandler handler)
            throws IOException, ParserException {

        final var tokeniser = new StreamTokenizer(in);
        try {
            tokeniser.resetSyntax();
            tokeniser.wordChars(WORD_CHAR_START, WORD_CHAR_END);
            tokeniser.whitespaceChars(WHITESPACE_CHAR_START,
                    WHITESPACE_CHAR_END);
            tokeniser.ordinaryChar(':');
            tokeniser.ordinaryChar(';');
            tokeniser.ordinaryChar('=');
            tokeniser.ordinaryChar('\t');
            tokeniser.eolIsSignificant(true);
            tokeniser.whitespaceChars(0, 0);
            tokeniser.quoteChar('"');

            parseCalendarList(tokeniser, in, handler);
        } catch (IOException | URISyntaxException | RuntimeException e) {

            if (e instanceof IOException) {
                throw (IOException) e;
            } else {
                throw new ParserException(e.getMessage(), getLineNumber(tokeniser, in), e);
            }
        }
    }

    /**
     * Parses multiple VCALENDARs from the specified stream tokeniser.
     * 
     * @param tokeniser
     * @param handler
     * @throws IOException
     * @throws URISyntaxException
     * @throws ParserException
     */
    private void parseCalendarList(final StreamTokenizer tokeniser, Reader in, 
            final ContentHandler handler) throws IOException,
            URISyntaxException, ParserException {

        // BEGIN:VCALENDAR
        int ntok = assertToken(tokeniser, in, Calendar.BEGIN, true, true);
        while (ntok != StreamTokenizer.TT_EOF) {
            parseCalendar(tokeniser, in, handler);
            absorbWhitespace(tokeniser, in);
            ntok = nextToken(tokeniser, in, true);
            if (ntok != StreamTokenizer.TT_EOF) {
                // every calendar in the stream opens with its own BEGIN delimiter (RFC 5545 section 3.4), so
                // read the next one as that delimiter rather than taking any content line following the first
                // calendar as the start of another. Each file of a set that was joined carries its own byte
                // order mark, so strip one here as well as before the first calendar..
                if (ntok != StreamTokenizer.TT_WORD || !isDelimiter(stripBom(tokeniser.sval), Calendar.BEGIN)) {
                    throw new ParserException(MessageFormat.format(UNEXPECTED_TOKEN_MESSAGE, Calendar.BEGIN,
                            ntok == StreamTokenizer.TT_WORD ? tokeniser.sval : ntok), getLineNumber(tokeniser, in));
                }
            }
        }
    }

    /**
     * Parses an iCalendar property list from the specified stream tokeniser.
     */
    private class PropertyListParser {

        /**
         * @param tokeniser
         * @throws IOException
         * @throws URISyntaxException
         * @throws URISyntaxException
         * @throws ParserException
         */
        public void parse(final StreamTokenizer tokeniser, Reader in,
                          final ContentHandler handler) throws IOException,
                URISyntaxException, ParserException {

            assertToken(tokeniser, in, StreamTokenizer.TT_WORD);

            while (!isDelimiter(tokeniser.sval, Component.END)) {
                // check for timezones observances or vevent/vtodo alarms..
                if (isDelimiter(tokeniser.sval, Component.BEGIN)) {
                    componentParser.parse(tokeniser, in, handler);
                } else if (tokeniser.ttype == StreamTokenizer.TT_WORD) {
                    // a quoted string also sets sval, but is never a valid property name and its
                    // backslash escapes are decoded by the tokeniser (e.g. \r\n)..
                    propertyParser.parse(tokeniser, in, handler);
                } else if (absorbWhitespaceEnabled) {
                    if (tokeniser.ttype == StreamTokenizer.TT_EOL) {
                        absorbWhitespace(tokeniser, in);
                    } else {
                        // a line that does not start with a name is dropped whole: reading on from its next word
                        // would turn text after a quoted name into a property..
                        skipLine(tokeniser, in);
                    }
                } else {
                    throw new ParserException("Invalid property name", getLineNumber(tokeniser, in));
                }
                nextToken(tokeniser, in, false);
                // assertToken(tokeniser, StreamTokenizer.TT_WORD);
            }
        }
    }

    /**
     * Parses an iCalendar property from the specified stream tokeniser.
     */
    private class PropertyParser {

        private static final String PARSE_DEBUG_MESSAGE = "Property [{0}]";

        private static final String PARSE_EXCEPTION_MESSAGE = "Property [{0}]";

        /**
         * @param tokeniser
         * @throws IOException
         * @throws ParserException
         * @throws URISyntaxException
         */
        private void parse(final StreamTokenizer tokeniser, Reader in,
                           final ContentHandler handler) throws IOException, ParserException,
                URISyntaxException {

            // trailing whitespace is a word character to the tokeniser, so strip it from the name (as for
            // component names, #175)..
            final var name = tokeniser.sval.stripTrailing();
            // debugging..
            if (log.isTraceEnabled()) {
                log.trace(MessageFormat.format(PARSE_DEBUG_MESSAGE, name));
            }

            // a line that is not a content line (e.g. a continuation that is not a valid fold) has a name that
            // could not be written back as the same line, so it is never taken as a property..
            if (!isValidPropertyName(name)) {
                if (absorbWhitespaceEnabled) {
                    skipLine(tokeniser, in);
                    return;
                }
                throw new ParserException("Invalid property name [" + name + "]", getLineNumber(tokeniser, in));
            }

            handler.startProperty(name);

            paramListParser.parse(tokeniser, in, handler);

            // contentline = name *(";" param ) ":" value CRLF (RFC 5545 section 3.1). Without the colon the
            // value would be read from wherever the parameter list stopped, up to the next line when it ended
            // the line, so the next property would be swallowed..
            if (tokeniser.ttype != ':') {
                if (absorbWhitespaceEnabled) {
                    // skip the line, leaving the property unfinished: the next startProperty discards it..
                    if (tokeniser.ttype != StreamTokenizer.TT_EOL) {
                        skipLine(tokeniser, in);
                    }
                    return;
                }
                throw new ParserException(MessageFormat.format(UNEXPECTED_TOKEN_MESSAGE, ':',
                        tokeniser.ttype), getLineNumber(tokeniser, in));
            }

            // it appears that control tokens (ie. ':') are allowed
            // after the first instance on a line is used.. as such
            // we must continue appending to value until EOL is
            // reached..
            // assertToken(tokeniser, StreamTokenizer.TT_WORD);

            // String value = tokeniser.sval;
            final var value = new StringBuilder();

            // assertToken(tokeniser,StreamTokenizer.TT_EOL);

            // DQUOTE is ordinary char for property value
            // From sec 4.3.11 of rfc-2445:
            // text       = *(TSAFE-CHAR / ":" / DQUOTE / ESCAPED-CHAR)
            //
            tokeniser.ordinaryChar('"');
            int nextToken = nextToken(tokeniser, in);

            while (nextToken != StreamTokenizer.TT_EOL) {

                if (tokeniser.ttype == StreamTokenizer.TT_WORD) {
                    value.append(tokeniser.sval);
                } else {
                    value.append((char) tokeniser.ttype);
                }

                nextToken = nextToken(tokeniser, in);
            }

            // reset DQUOTE to be quote char
            tokeniser.quoteChar('"');

            handler.propertyValue(value.toString());
            handler.endProperty(name);
        }
    }

    /**
     * Parses a list of iCalendar parameters by parsing the specified stream tokeniser.
     */
    private class ParameterListParser {

        /**
         * @param tokeniser
         * @throws IOException
         * @throws ParserException
         * @throws URISyntaxException
         */
        public void parse(final StreamTokenizer tokeniser, Reader in,
                          final ContentHandler handler) throws IOException, ParserException,
                URISyntaxException {

            while (nextToken(tokeniser, in) == ';') {
                paramParser.parse(tokeniser, in, handler);
            }
        }
    }

    private class ParameterParser {

        /**
         * @param tokeniser
         * @param handler
         * @throws IOException
         * @throws ParserException
         * @throws URISyntaxException
         */
        private void parse(final StreamTokenizer tokeniser, Reader in,
                           final ContentHandler handler) throws IOException, ParserException,
                URISyntaxException {

            assertToken(tokeniser, in, StreamTokenizer.TT_WORD);

            final var paramName = tokeniser.sval;

            // debugging..
            if (log.isTraceEnabled()) {
                log.trace("Parameter [{}]", paramName);
            }

            assertToken(tokeniser, in, '=');

            final var paramValue = new StringBuilder();

            // a quoted value is read token by token rather than with the tokeniser's quote handling, which
            // decodes C-style escapes: a backslash is a literal character of a quoted-string (RFC 5545
            // section 3.1), so CN="C:\" must not escape its closing quote and swallow the next content line.
            // A comma separates the values of a multi-valued parameter (MEMBER, DELEGATED-TO), so it is read
            // as a token of its own..
            tokeniser.ordinaryChar('"');
            tokeniser.ordinaryChar(',');
            try {
                // param = param-name "=" param-value *("," param-value)
                parseValue(tokeniser, in, paramValue);
                while (nextToken(tokeniser, in) == ',') {
                    paramValue.append(',');
                    parseValue(tokeniser, in, paramValue);
                }
                tokeniser.pushBack();
            } finally {
                tokeniser.wordChars(',', ',');
                tokeniser.quoteChar('"');
            }

            try {
                handler.parameter(paramName, paramValue.toString());
            } catch (ClassCastException cce) {
                throw new ParserException("Error parsing parameter", getLineNumber(tokeniser, in), cce);
            }
        }

        /**
         * Appends one param-value, quoted (with its quotes) or not, to the parameter value.
         */
        private void parseValue(final StreamTokenizer tokeniser, Reader in, final StringBuilder paramValue)
                throws IOException, ParserException {

            int nextToken = nextToken(tokeniser, in);
            if (nextToken == '"') {
                paramValue.append('"');
                nextToken = nextToken(tokeniser, in);
                while (nextToken != '"' && nextToken != StreamTokenizer.TT_EOL) {
                    appendToken(tokeniser, paramValue);
                    nextToken = nextToken(tokeniser, in);
                }
                if (nextToken == StreamTokenizer.TT_EOL) {
                    // an unterminated quoted-string ends at the end of the line, as it did with the
                    // tokeniser's quote handling..
                    tokeniser.pushBack();
                }
                paramValue.append('"');
            } else if (nextToken != ';' && nextToken != ':' && nextToken != ','
                    && nextToken != StreamTokenizer.TT_EOL) {
                // a word, or an ordinary character such as a control character (U+0015..U+001F) or "=", which
                // begins the value as well: taking the value as empty here would leave its text to be read as
                // the start of the property value..
                appendToken(tokeniser, paramValue);
                // check for additional words to account for equals (=) in param-value
                nextToken = nextToken(tokeniser, in);

                // note: a line break ends an unquoted value, as a content line ends at CRLF (RFC 5545
                // section 3.1) and reading on would take in the property on the next line. Relaxed parsing
                // still reads it as part of the value, as some producers write one raw there (e.g. the
                // address in Apple's X-APPLE-STRUCTURED-LOCATION X-TITLE)..
                while (nextToken != ';' && nextToken != ':' && nextToken != ','
                        && nextToken != StreamTokenizer.TT_EOL
                        || isEscapedSemicolon(nextToken, paramValue)
                        || isLineBreakInValue(nextToken)) {

                    appendToken(tokeniser, paramValue);
                    nextToken = nextToken(tokeniser, in);
                }
                tokeniser.pushBack();
            } else {
                tokeniser.pushBack();
            }
        }

        private void appendToken(final StreamTokenizer tokeniser, final StringBuilder paramValue) {
            if (tokeniser.ttype == StreamTokenizer.TT_WORD) {
                paramValue.append(tokeniser.sval);
            } else {
                paramValue.append((char) tokeniser.ttype);
            }
        }

        // Apple's X-APPLE-STRUCTURED-LOCATION emits parameter values like
        // `X-TITLE=Hauptstraße 1-5\; 4041 Linz`. RFC 5545 doesn't permit a
        // semicolon (escaped or otherwise) inside a parameter value, so under
        // relaxed parsing we treat `\;` as a literal part of the value rather
        // than a parameter separator.
        private boolean isEscapedSemicolon(int token, StringBuilder paramValue) {
            return absorbWhitespaceEnabled && token == ';'
                    && paramValue.length() > 0
                    && paramValue.charAt(paramValue.length() - 1) == '\\';
        }

        // Under relaxed parsing a raw line break inside an unquoted param-value is read as part of the
        // value, for producers that write one there (e.g. Apple's X-APPLE-STRUCTURED-LOCATION X-TITLE).
        private boolean isLineBreakInValue(int token) {
            return absorbWhitespaceEnabled && token == StreamTokenizer.TT_EOL;
        }
    }

    /**
     * Parses an iCalendar component list from the specified stream tokeniser.
     */
    private class ComponentListParser {

        /**
         * @param tokeniser
         * @throws IOException
         * @throws URISyntaxException
         * @throws ParserException
         */
        private void parse(final StreamTokenizer tokeniser, Reader in,
                           final ContentHandler handler) throws IOException,
                URISyntaxException, ParserException {

            while (isDelimiter(tokeniser.sval, Component.BEGIN)) {
                componentParser.parse(tokeniser, in, handler);
                absorbWhitespace(tokeniser, in);
                nextToken(tokeniser, in, false);
                // assertToken(tokeniser, StreamTokenizer.TT_WORD);
            }
        }
    }

    /**
     * Parses an iCalendar component from the specified stream tokeniser.
     */
    private class ComponentParser {

        /**
         * @param tokeniser
         * @throws IOException
         * @throws URISyntaxException
         * @throws ParserException
         */
        private void parse(final StreamTokenizer tokeniser, Reader in,
                           final ContentHandler handler) throws IOException,
                URISyntaxException, ParserException {

            assertToken(tokeniser, in, ':');

            assertToken(tokeniser, in, StreamTokenizer.TT_WORD);

            // trailing whitespace is a word character to the tokeniser, so strip it from the name (#175)..
            final var name = tokeniser.sval.stripTrailing();

            handler.startComponent(name);

            assertToken(tokeniser, in, StreamTokenizer.TT_EOL);
            absorbWhitespace(tokeniser, in);

            propertyListParser.parse(tokeniser, in, handler);

            /*
             * // a special case for VTIMEZONE component which contains
             * // sub-components.. 
             * if (Component.VTIMEZONE.equals(name)) {
             *     parseComponentList(tokeniser, handler);
             * }
             * // VEVENT/VTODO components may optionally have embedded VALARM
             * // components.. 
             * else if ((Component.VEVENT.equals(name) || Component.VTODO.equals(name))
             *         &amp;&amp; Component.BEGIN.equals(tokeniser.sval)) {
             *     parseComponentList(tokeniser, handler);
             * }
             */

            assertToken(tokeniser, in, ':');

            assertToken(tokeniser, in, name);

            assertToken(tokeniser, in, StreamTokenizer.TT_EOL);

            handler.endComponent(name);
        }
    }

    /**
     * Asserts that the next token in the stream matches the specified token.
     *
     * @param tokeniser stream tokeniser to perform assertion on
     * @param token     expected token
     * @return int value of the ttype field of the tokeniser
     * @throws IOException     when unable to read from stream
     * @throws ParserException when next token in the stream does not match the expected token
     */
    private int assertToken(final StreamTokenizer tokeniser, Reader in, final int token)
            throws IOException, ParserException {

        int ntok = nextToken(tokeniser, in);
        if (ntok != token) {
            throw new ParserException(MessageFormat.format(UNEXPECTED_TOKEN_MESSAGE, token, tokeniser.ttype), getLineNumber(tokeniser, in));
        }

        if (log.isTraceEnabled()) {
            log.trace("[{}]", token);
        }
        return ntok;
    }

    /**
     * Asserts that the next token in the stream matches the specified token. This method is case-sensitive.
     *
     * @param tokeniser
     * @param token
     * @return int value of the ttype field of the tokeniser
     * @throws IOException
     * @throws ParserException
     */
    private int assertToken(final StreamTokenizer tokeniser, Reader in, final String token)
            throws IOException, ParserException {
        return assertToken(tokeniser, in, token, false, false);
    }

    /**
     * Asserts that the next token in the stream matches the specified token.
     *
     * @param tokeniser stream tokeniser to perform assertion on
     * @param in
     * @param token     expected token
     * @param ignoreCase
     * @param isBeginToken
     * @return int value of the ttype field of the tokeniser
     * @throws IOException     when unable to read from stream
     * @throws ParserException when next token in the stream does not match the expected token
     */
    private int assertToken(final StreamTokenizer tokeniser, Reader in,
            final String token, final boolean ignoreCase, final boolean isBeginToken) throws IOException,
            ParserException {

        // ensure next token is a word token..
        String sval;
        int ntok;
        if(isBeginToken) {
            ntok = skipNewLines(tokeniser, in, token);
            sval = stripBom(tokeniser.sval);
        } else {
            ntok = assertToken(tokeniser, in, StreamTokenizer.TT_WORD);
            sval = tokeniser.sval;
        }
        // trailing whitespace on a BEGIN/END line (or a folded whitespace-only line after it) is a word
        // character to the tokeniser, so strip it before comparing (#175)..
        sval = sval != null ? sval.stripTrailing() : null;

        if (ignoreCase) {
            if (!token.equalsIgnoreCase(sval)) {
                throw new ParserException(MessageFormat.format(UNEXPECTED_TOKEN_MESSAGE, token, sval), getLineNumber(tokeniser, in));
            }
        }
        else if (!token.equals(sval)) {
            throw new ParserException(MessageFormat.format(UNEXPECTED_TOKEN_MESSAGE, token, sval), getLineNumber(tokeniser, in));
        }

        if (log.isTraceEnabled()) {
            log.trace("[{}]", token);
        }
        return ntok;
    }

    /**
     * Skip newlines and linefeed at the beginning.
     * 
     * @param tokeniser
     * @param in
     * @param token
     * @return int value of the ttype field of the tokeniser
     * @throws ParserException
     * @throws IOException
     */
    private int skipNewLines(StreamTokenizer tokeniser, Reader in, String token) throws ParserException, IOException {
        for (int i = 0;; i++) {
            try {
                return assertToken(tokeniser, in, StreamTokenizer.TT_WORD);
            } catch (ParserException exc) {
                //Skip a maximum of 10 newlines, linefeeds etc at the beginning
                if (i == IGNORE_BEGINNING_NON_WORD_COUNT) {
                    throw exc;
                }
            }
        }
    }

    /**
     * Removes a byte order mark from the start of a token, so that the delimiter following it is read as that
     * delimiter rather than as a name of its own. A UTF-8 mark decodes to {@code U+FEFF}, which is not a word
     * character to the tokeniser and is skipped with the other leading non-word tokens, but a reader for a
     * charset that does not recognise it decodes its bytes as word characters instead.
     *
     * @param sval a token read by the tokeniser
     * @return the token without a leading byte order mark
     */
    private static @Nullable String stripBom(final @Nullable String sval) {
        if (sval != null) {
            for (String bom : BYTE_ORDER_MARKS) {
                if (sval.startsWith(bom)) {
                    return sval.substring(bom.length());
                }
            }
        }
        return sval;
    }

    /**
     * A BEGIN or END line read as a property is built as a property of that name, which is written back out as a
     * delimiter, so the calendar that is written has a different component structure from the one that was parsed.
     * The name is matched as RFC 5545 section 3.1 defines it: names are case-insensitive, and trailing whitespace
     * is a word character to the tokeniser, as for component names (#175).
     *
     * @param sval      a token read by the tokeniser
     * @param delimiter {@link Component#BEGIN} or {@link Component#END}
     * @return true if the token is that delimiter
     */
    private static boolean isDelimiter(final @Nullable String sval, final String delimiter) {
        return sval != null && delimiter.equalsIgnoreCase(sval.stripTrailing());
    }

    /**
     * @param name a property name read by the tokeniser
     * @return true if the name can be the name of a content line: not empty, and without whitespace, control
     * characters or a DQUOTE, all of which the tokeniser accepts in a word but which would not be written back
     * as the same line
     */
    private static boolean isValidPropertyName(final String name) {
        return !name.isEmpty() && name.chars().noneMatch(c -> c <= ' ' || c == '"' || c == 0x7F);
    }

    /**
     * Skips the remaining tokens of the current line, up to and including its end.
     */
    private void skipLine(final StreamTokenizer tokeniser, Reader in) throws IOException, ParserException {
        if (log.isWarnEnabled()) {
            log.warn("Skipping a line that is not a valid content line, at line {}", getLineNumber(tokeniser, in));
        }
        while (nextToken(tokeniser, in) != StreamTokenizer.TT_EOL) {
            // skip..
        }
    }

    /**
     * Absorbs extraneous newlines.
     *
     * @param tokeniser
     * @param in
     * @return int value of the ttype field of the tokeniser
     * @throws IOException
     */
    private void absorbWhitespace(final StreamTokenizer tokeniser, Reader in) throws IOException, ParserException {
        while (nextToken(tokeniser, in, true) == StreamTokenizer.TT_EOL) {
            if (log.isTraceEnabled()) {
                log.trace("Absorbing extra whitespace..");
            }
        }
        if (log.isTraceEnabled()) {
            log.trace("Aborting: absorbing extra whitespace complete");
        }
        /* In effect, we only want to absorb extra newlines after the current
         * token, and not absorb the current token, even if it is a newline.
         */
        tokeniser.pushBack();
    }

    /**
     * @param tokeniser
     * @param in
     * @return int value of the ttype field of the tokeniser
     */
    private int getLineNumber(StreamTokenizer tokeniser, Reader in) {
        int line = tokeniser.lineno();
        if (tokeniser.ttype == StreamTokenizer.TT_EOL) {
            line -= 1;
        }
        if (in instanceof UnfoldingReader) {
            // need to take unfolded lines into account
            final int unfolded = ((UnfoldingReader) in).getLinesUnfolded();
            line += unfolded;
        }
        return line;
    }

    /**
     * 
     * @param tokeniser
     * @param in
     * @return int value of the ttype field of the tokeniser
     * @throws IOException
     * @throws ParserException
     */
    private int nextToken(StreamTokenizer tokeniser, Reader in) throws IOException, ParserException {
        return nextToken(tokeniser, in, false);
    }

    /**
     * Reads the next token from the tokeniser.
     * This method throws a ParserException when reading EOF.
     *
     * @param tokeniser
     * @param in
     * @param ignoreEOF
     * @return int value of the ttype field of the tokeniser
     * @throws ParserException When reading EOF.
     */
    private int nextToken(StreamTokenizer tokeniser, Reader in, boolean ignoreEOF) throws IOException, ParserException {
        int token = tokeniser.nextToken();
        if (!ignoreEOF && token == StreamTokenizer.TT_EOF) {
            throw new ParserException("Unexpected end of file", getLineNumber(tokeniser, in));
        }
        return token;
    }
}

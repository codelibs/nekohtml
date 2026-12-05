/*
 * Copyright 2012-2025 CodeLibs Project and the Others.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND,
 * either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package org.codelibs.nekohtml.sax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Tests that implied end tags are found in linear time behind long runs of unclosed formatting elements. The SAX
 * parser is used so that the time does not include building a deeply nested DOM.
 *
 * @author CodeLibs Project
 */
public class HTMLTagBalancerFilterQuadraticTest {

    private String events(final String html) throws Exception {
        final StringBuilder events = new StringBuilder();
        final HTMLSAXParser parser = new HTMLSAXParser();
        parser.setContentHandler(new DefaultHandler() {
            @Override
            public void startElement(final String uri, final String localName, final String qName, final Attributes atts) {
                events.append('<').append(qName).append('>');
            }

            @Override
            public void endElement(final String uri, final String localName, final String qName) {
                events.append("</").append(qName).append('>');
            }

            @Override
            public void characters(final char[] ch, final int start, final int length) {
                events.append(ch, start, length);
            }
        });
        parser.parse(new InputSource(new StringReader(html)));
        return events.toString();
    }

    @Test
    public void testImpliedEndTagBehindFormattingElements() throws Exception {
        assertEquals("<HTML><BODY><UL><LI><B><I>x</I></B></LI><LI>y</LI></UL></BODY></HTML>", events("<ul><li><b><i>x<li>y</ul>"));
        assertEquals("<HTML><BODY><P><B>x</B></P><DIV>y</DIV></BODY></HTML>", events("<p><b>x<div>y</div>"));
        assertEquals("<HTML><BODY><LI><DIV><B>x<LI>y</LI></B></DIV></LI></BODY></HTML>", events("<li><div><b>x<li>y"));
    }

    @Test
    public void testManyStartTagsBehindManyFormattingElements() throws Exception {
        for (final String[] shape : new String[][] { { "", "<li>x" }, { "", "<div>x</div>" }, { "<li><div>", "<li>x" },
                { "<p><span>", "<div>x</div>" } }) {
            final String html = shape[0] + "<b>".repeat(100_000) + shape[1].repeat(100_000);
            final long t0 = System.nanoTime();
            events(html);
            assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - t0) < 20, "should parse in seconds: " + shape[0] + shape[1]);
        }
    }

    @Test
    public void testImpliedEndTagThroughManyFormattingElements() throws Exception {
        final long t0 = System.nanoTime();
        final String events = events("<ul><li>" + "<b>".repeat(100_000) + "<li>y</ul>");
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - t0) < 20, "should parse in seconds");
        assertTrue(events.endsWith("</B></LI><LI>y</LI></UL></BODY></HTML>"), events.substring(events.length() - 60));
    }
}

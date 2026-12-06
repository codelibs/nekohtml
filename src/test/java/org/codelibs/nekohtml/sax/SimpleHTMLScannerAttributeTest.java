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
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Tests the handling of the attributes of tags which have very many of them.
 *
 * @author CodeLibs Project
 */
public class SimpleHTMLScannerAttributeTest {

    private Attributes attributesOfDiv(final String html) throws Exception {
        final AttributesImpl found = new AttributesImpl();
        final HTMLSAXParser parser = new HTMLSAXParser();
        parser.setContentHandler(new DefaultHandler() {
            @Override
            public void startElement(final String uri, final String localName, final String qName, final Attributes atts) {
                if ("DIV".equals(qName)) {
                    found.setAttributes(atts);
                }
            }
        });
        parser.parse(new InputSource(new StringReader(html)));
        return found;
    }

    private String numbered(final int count) {
        final StringBuilder html = new StringBuilder("<div");
        for (int i = 0; i < count; i++) {
            html.append(" a").append(i).append('=').append(i);
        }
        return html.toString();
    }

    @Test
    public void testFirstOfDuplicateAttributesWins() throws Exception {
        for (final int count : new int[] { 1, 15, 16, 17, 100 }) {
            final Attributes atts = attributesOfDiv(numbered(count) + " a0=x A" + (count - 1) + "=y b=1 B=2>");
            assertEquals(count + 1, atts.getLength(), "attributes: " + count);
            assertEquals("0", atts.getValue("a0"), "attributes: " + count);
            assertEquals(String.valueOf(count - 1), atts.getValue("a" + (count - 1)), "attributes: " + count);
            assertEquals("1", atts.getValue("b"), "attributes: " + count);
        }
    }

    @Test
    public void testNamesDoNotCarryOverToTheNextTag() throws Exception {
        final Attributes atts = attributesOfDiv(numbered(100) + "></div>" + numbered(40) + ">");
        assertEquals(40, atts.getLength());
    }

    @Test
    public void testManyAttributesParseInLinearTime() throws Exception {
        final String html = numbered(200_000) + ">";
        final long t0 = System.nanoTime();
        assertEquals(200_000, attributesOfDiv(html).getLength());
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - t0) < 20, "200k attributes should parse in seconds");
    }
}

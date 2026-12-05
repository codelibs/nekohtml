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
package org.codelibs.nekohtml.parsers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.function.Predicate;

import org.codelibs.nekohtml.sax.HTMLSAXConfiguration;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Tests for the maximum element depth of {@link DOMParser}.
 */
public class DOMParserMaxElementDepthTest {

    private static Document parse(final String html, final Object maxDepth) throws Exception {
        final DOMParser parser = new DOMParser();
        if (maxDepth != null) {
            parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH, maxDepth);
        }
        parser.parse(new InputSource(new StringReader(html)));
        return parser.getDocument();
    }

    /** The depth of the deepest element, HTML being 1. */
    private static int elementDepth(final Document document) {
        int max = 0;
        final org.w3c.dom.NodeList elements = document.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            int depth = 0;
            for (Node node = elements.item(i); node.getNodeType() == Node.ELEMENT_NODE; node = node.getParentNode()) {
                depth++;
            }
            max = Math.max(max, depth);
        }
        return max;
    }

    private static String nested(final int levels, final String inner) {
        return "<html><body>" + "<div>".repeat(levels) + inner + "</div>".repeat(levels) + "<p>after</p></body></html>";
    }

    @Test
    public void test_defaultLimit() throws Exception {
        final Document document = parse(nested(2000, "word<script>code</script><nav>menu</nav>"), null);

        assertEquals(HTMLSAXConfiguration.DEFAULT_MAX_ELEMENT_DEPTH, elementDepth(document));
        assertEquals(2000, document.getElementsByTagName("DIV").getLength());
        // the content of an element stays in that element
        assertEquals("code", document.getElementsByTagName("SCRIPT").item(0).getTextContent());
        assertEquals("menu", document.getElementsByTagName("NAV").item(0).getTextContent());
        // the end tags are still balanced: what follows the nesting is a child of BODY again
        final Element p = (Element) document.getElementsByTagName("P").item(0);
        assertEquals("BODY", p.getParentNode().getNodeName());
        assertEquals("wordcodemenuafter", document.getElementsByTagName("BODY").item(0).getTextContent());
    }

    @Test
    public void test_belowLimitUnchanged() throws Exception {
        final String html = nested(100, "a<b>b</b>c");
        final Document limited = parse(html, null);
        final Document unlimited = parse(html, 0);

        assertEquals(true, limited.isEqualNode(unlimited));
    }

    @Test
    public void test_noLimit() throws Exception {
        assertEquals(1002, elementDepth(parse(nested(1000, "x"), 0)));
    }

    @Test
    public void test_elementsBeyondLimitStayInDocumentOrder() throws Exception {
        final Document document =
                parse("<html><body><div id=\"a\">1<span class=\"s\">2<b>3</b>4<!--c--></span>5</div>6</body></html>", "4");

        final Element a = (Element) document.getElementsByTagName("DIV").item(0);
        final Element span = (Element) document.getElementsByTagName("SPAN").item(0);
        final Element b = (Element) document.getElementsByTagName("B").item(0);
        assertEquals(a, span.getParentNode());
        assertEquals(a, b.getParentNode());
        assertEquals("s", span.getAttribute("class"));
        // text which follows a flattened element cannot go back into its own element without moving up
        assertEquals("2", span.getTextContent());
        assertEquals("12345", a.getTextContent());
        assertEquals("123456", document.getElementsByTagName("BODY").item(0).getTextContent());
        assertEquals(Node.COMMENT_NODE, a.getChildNodes().item(4).getNodeType());
    }

    @Test
    public void test_textContentSameAsWithoutLimit() throws Exception {
        final String html =
                "<html><body>" + "<div>a<span>b".repeat(30) + "<p>x<script>y</script>z</p>" + "c</span>d</div>".repeat(30)
                        + "e</body></html>";
        final String expected = parse(html, 0).getElementsByTagName("BODY").item(0).getTextContent();

        for (int limit = 3; limit < 70; limit++) {
            final Document document = parse(html, limit);
            assertEquals(expected, document.getElementsByTagName("BODY").item(0).getTextContent(), "limit " + limit);
            assertTrue(elementDepth(document) <= limit, "limit " + limit);
        }
    }

    @Test
    public void test_preserveFilter() throws Exception {
        final String html =
                "<html><body><div><div>1<nav>2<ul><li><nav>3</nav>4</li></ul>5</nav>6<span class=\"ad\">7<i>8</i>9</span>0"
                        + "</div></div></body></html>";
        final Predicate<Element> filter = e -> "NAV".equals(e.getTagName()) || "ad".equals(e.getAttribute("class"));
        for (int limit = 3; limit <= 4; limit++) {
            final DOMParser parser = new DOMParser();
            parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH, limit);
            parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH_PRESERVE_FILTER, filter);
            parser.parse(new InputSource(new StringReader(html)));
            final Document document = parser.getDocument();

            assertEquals("1234567890", document.getElementsByTagName("BODY").item(0).getTextContent());
            assertTrue(elementDepth(document) <= limit + 1);
            // everything within a selected element stays within it
            assertEquals("2345", document.getElementsByTagName("NAV").item(0).getTextContent());
            assertEquals("789", document.getElementsByTagName("SPAN").item(0).getTextContent());
        }
    }

    @Test
    public void test_preserveFilterBeyondDefaultLimit() throws Exception {
        final DOMParser parser = new DOMParser();
        parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH_PRESERVE_FILTER, (Predicate<Element>) e -> "NAV".equals(e.getTagName()));
        parser.parse(new InputSource(new StringReader(nested(1500, "<nav>" + "<div>".repeat(1500) + "menu<a href=\"/m\">link</a>"
                + "</div>".repeat(1500) + "tail</nav>word"))));
        final Document document = parser.getDocument();

        assertTrue(elementDepth(document) <= HTMLSAXConfiguration.DEFAULT_MAX_ELEMENT_DEPTH + 1);
        assertEquals(1, document.getElementsByTagName("NAV").getLength());
        assertEquals("menulinktail", document.getElementsByTagName("NAV").item(0).getTextContent());
        assertEquals(1, document.getElementsByTagName("A").getLength());
        assertEquals("menulinktailwordafter", document.getElementsByTagName("BODY").item(0).getTextContent());
    }

    @Test
    public void test_preserveFilterReusedParser() throws Exception {
        final DOMParser parser = new DOMParser();
        parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH, 3);
        parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH_PRESERVE_FILTER, (Predicate<Element>) e -> true);
        for (int i = 0; i < 2; i++) {
            parser.parse(new InputSource(new StringReader("<html><body><div><b>1</b>2</div></body></html>")));
            assertEquals("12", parser.getDocument().getElementsByTagName("DIV").item(0).getTextContent());
        }
        parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH_PRESERVE_FILTER, null);
        assertThrows(SAXException.class, () -> parser.setProperty(HTMLSAXConfiguration.MAX_ELEMENT_DEPTH_PRESERVE_FILTER, "nav"));
    }

    @Test
    public void test_smallLimit() throws Exception {
        assertEquals(3, elementDepth(parse(nested(10, "x"), 1)));
    }

    @Test
    public void test_invalidValue() {
        assertThrows(SAXException.class, () -> parse("<p>x</p>", "deep"));
    }
}

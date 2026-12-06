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

import java.util.Stack;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.xml.parsers.DocumentBuilder;

import org.w3c.dom.Comment;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.DefaultHandler;

/**
 * SAX ContentHandler that builds a DOM tree.
 *
 * @author CodeLibs Project
 */
class SAXToDOMHandler extends DefaultHandler implements LexicalHandler {

    /** Logger for this class. */
    private static final Logger logger = Logger.getLogger(SAXToDOMHandler.class.getName());

    /** System property name for strict DOM mode. */
    private static final String PROPERTY_DOM_STRICT = "nekohtml.dom.strict";

    /**
     * Enum representing the DOM strict mode state.
     */
    private enum DOMStrictMode {
        /** Property not set - use DEBUG level for warnings */
        NOT_SET,
        /** Property explicitly set to "false" - use WARN level */
        FALSE,
        /** Property set to "true" - throw exceptions */
        TRUE
    }

    /**
     * Determines the current DOM strict mode based on system property.
     *
     * @return The DOM strict mode state
     */
    private static DOMStrictMode getDOMStrictMode() {
        final String propertyValue = System.getProperty(PROPERTY_DOM_STRICT);
        if (propertyValue == null) {
            return DOMStrictMode.NOT_SET;
        } else if ("true".equalsIgnoreCase(propertyValue)) {
            return DOMStrictMode.TRUE;
        } else {
            return DOMStrictMode.FALSE;
        }
    }

    /** The document builder. */
    private final DocumentBuilder documentBuilder;

    /** The DOM document being built. */
    private Document document;

    /** Stack of elements being built. */
    private final Stack<Node> elementStack;

    /** Current text buffer. */
    private StringBuilder textBuffer;

    /** Skip depth for elements that couldn't be added to DOM. */
    private int skipDepth;

    /** Depth down to which elements are nested as in the input, one less than the maximum depth; 0 means no limit. */
    private final int nestingDepth;

    /** Selects the elements below the maximum depth whose content has to stay inside them; may be null. */
    private final Predicate<Element> preserveFilter;

    /** The stack position of the outermost preserved element open below the maximum depth, or 0 if there is none. */
    private int preservedPosition;

    /**
     * Constructor for a handler that does not limit the element depth.
     *
     * @param documentBuilder The document builder
     */
    public SAXToDOMHandler(final DocumentBuilder documentBuilder) {
        this(documentBuilder, 0, null);
    }

    /**
     * Constructor.
     *
     * @param documentBuilder The document builder
     * @param maxElementDepth Maximum depth of an element in the DOM; 0 or less means no limit
     * @param preserveFilter Selects the elements below the maximum depth whose content stays inside them; may be null
     */
    public SAXToDOMHandler(final DocumentBuilder documentBuilder, final int maxElementDepth, final Predicate<Element> preserveFilter) {
        this.preserveFilter = preserveFilter;
        this.documentBuilder = documentBuilder;
        this.elementStack = new Stack<>();
        // the elements below the nesting depth need one level of their own; HTML and BODY always nest
        this.nestingDepth = maxElementDepth > 0 ? Math.max(maxElementDepth, 3) - 1 : 0;
    }

    /**
     * Gets the built DOM document.
     *
     * @return The DOM document
     */
    public Document getDocument() {
        return document;
    }

    @Override
    public void startDocument() throws SAXException {
        if (logger.isLoggable(Level.FINE)) {
            logger.fine("Starting DOM document building");
        }
        document = documentBuilder.newDocument();
        elementStack.clear();
        elementStack.push(document);
        textBuffer = new StringBuilder();
        skipDepth = 0;
        preservedPosition = 0;
    }

    @Override
    public void endDocument() throws SAXException {
        flushText();
        elementStack.clear();
        if (logger.isLoggable(Level.FINE)) {
            logger.fine("Completed DOM document building");
        }
    }

    @Override
    public void startElement(final String uri, final String localName, final String qName, final Attributes attributes) throws SAXException {
        flushText();

        // If we're already skipping elements, increment skip depth and return
        if (skipDepth > 0) {
            skipDepth++;
            if (logger.isLoggable(Level.FINER)) {
                logger.finer("Skipping element (skip depth " + skipDepth + "): " + qName);
            }
            return;
        }

        // Defensive check: ensure document is initialized (startDocument was called)
        if (document == null) {
            final DOMStrictMode strictMode = getDOMStrictMode();
            if (strictMode == DOMStrictMode.TRUE) {
                // In strict mode, throw exception
                throw new SAXException("Attempted to start element <" + qName + "> before startDocument() was called. "
                        + "The DOM document has not been initialized.");
            } else {
                // In lenient mode, log and return early
                final String message =
                        "Attempted to start element <" + qName + "> before startDocument() was called. "
                                + "The DOM document has not been initialized. Skipping this element and its children. " + "(Use -D"
                                + PROPERTY_DOM_STRICT + "=true to fail on such errors)";
                if (strictMode == DOMStrictMode.FALSE) {
                    // Property explicitly set to false - log as warning
                    logger.warning(message);
                } else {
                    // Property not set - log as debug
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine(message);
                    }
                }
                // Start skipping this element and its children
                skipDepth = 1;
                return;
            }
        }

        // Create element
        final Element element = document.createElement(qName);
        if (logger.isLoggable(Level.FINER)) {
            logger.finer("Creating DOM element: " + qName);
        }

        // Add attributes
        for (int i = 0; i < attributes.getLength(); i++) {
            element.setAttribute(attributes.getQName(i), attributes.getValue(i));
        }

        // Defensive check: ensure stack is not empty before peeking
        if (elementStack.isEmpty()) {
            final DOMStrictMode strictMode = getDOMStrictMode();
            if (strictMode == DOMStrictMode.TRUE) {
                // In strict mode, throw exception
                throw new SAXException("Attempted to start element <" + qName + "> with empty element stack. "
                        + "This may indicate startElement() was called before startDocument() or due to unbalanced tags.");
            } else {
                // In lenient mode, skip this element and its children
                final String message =
                        "Attempted to start element <" + qName + "> with empty element stack. "
                                + "This may indicate startElement() was called before startDocument() or due to unbalanced tags. "
                                + "Skipping this element and its children. (Use -D" + PROPERTY_DOM_STRICT + "=true to fail on such errors)";
                if (strictMode == DOMStrictMode.FALSE) {
                    // Property explicitly set to false - log as warning
                    logger.warning(message);
                } else {
                    // Property not set - log as debug
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine(message);
                    }
                }
                // Start skipping this element and its children
                skipDepth = 1;
                return;
            }
        }

        // The stack holds the document and the open elements, so this is the depth of the new element
        final int depth = elementStack.size();
        final boolean tooDeep = nestingDepth > 0 && depth > nestingDepth;

        // Add to parent
        final Node parent = tooDeep ? containerBelowLimit() : elementStack.peek();
        try {
            parent.appendChild(element);
        } catch (final org.w3c.dom.DOMException e) {
            // Handle HIERARCHY_REQUEST_ERR and other DOM exceptions gracefully
            // This can occur when HTML structure violates DOM hierarchy rules
            // (e.g., block elements inside inline elements)
            final DOMStrictMode strictMode = getDOMStrictMode();
            if (strictMode == DOMStrictMode.TRUE) {
                // In strict mode, propagate the exception
                throw new SAXException("DOM hierarchy violation: " + e.getMessage(), e);
            } else {
                // In lenient mode, skip this element and all its children
                final String message =
                        "Could not append element <" + qName + "> to parent <" + parent.getNodeName() + ">: " + e.getMessage() + " (Use -D"
                                + PROPERTY_DOM_STRICT + "=true to fail on such errors)";
                if (strictMode == DOMStrictMode.FALSE) {
                    // Property explicitly set to false - log as warning
                    logger.warning(message);
                } else {
                    // Property not set - log as debug
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine(message);
                    }
                }
                // Start skipping this element and its children
                skipDepth = 1;
                return;
            }
        }

        // Push onto stack
        elementStack.push(element);

        if (tooDeep && preservedPosition == 0 && preserveFilter != null && preserveFilter.test(element)) {
            preservedPosition = depth;
        }
    }

    @Override
    public void endElement(final String uri, final String localName, final String qName) throws SAXException {
        flushText();

        // If we're skipping elements, decrement skip depth and return
        if (skipDepth > 0) {
            skipDepth--;
            if (logger.isLoggable(Level.FINER)) {
                logger.finer("Unskipping element (skip depth " + skipDepth + "): " + qName);
            }
            return;
        }

        // Defensive check: ensure stack is not empty and top matches the element being closed
        if (!elementStack.isEmpty()) {
            final Node topElement = elementStack.peek();
            // Only pop if the top element matches the closing tag
            if (topElement.getNodeName().equals(qName)) {
                elementStack.pop();
                if (elementStack.size() == preservedPosition) {
                    preservedPosition = 0;
                }
                if (logger.isLoggable(Level.FINER)) {
                    logger.finer("Popped element from DOM stack: " + qName + " (stack depth: " + elementStack.size() + ")");
                }
            } else {
                // Top element doesn't match - this is a mismatched tag
                final DOMStrictMode strictMode = getDOMStrictMode();
                final String message =
                        "Mismatched end tag: expected </" + topElement.getNodeName() + "> but found </" + qName + ">. "
                                + "Ignoring this end tag. This may indicate malformed HTML.";
                if (strictMode == DOMStrictMode.FALSE) {
                    // Property explicitly set to false - log as warning
                    logger.warning(message);
                } else {
                    // Property not set - log as debug
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine(message);
                    }
                }
                // Don't pop - just ignore this mismatched end tag
            }
        } else {
            // Log warning when attempting to pop from empty stack
            // This indicates a potential parsing inconsistency
            final DOMStrictMode strictMode = getDOMStrictMode();
            final String message =
                    "Attempted to pop element <" + qName + "> from empty element stack. "
                            + "This may indicate mismatched start/end tags in the HTML document.";
            if (strictMode == DOMStrictMode.FALSE) {
                // Property explicitly set to false - log as warning
                logger.warning(message);
            } else {
                // Property not set - log as debug
                if (logger.isLoggable(Level.FINE)) {
                    logger.fine(message);
                }
            }
        }
    }

    @Override
    public void characters(final char[] ch, final int start, final int length) throws SAXException {
        // Defensive check: ensure textBuffer is initialized (startDocument was called)
        if (textBuffer == null) {
            return;
        }
        textBuffer.append(ch, start, length);
    }

    /**
     * Flushes accumulated text to the current element.
     */
    private void flushText() {
        // Defensive check: ensure textBuffer is initialized (startDocument was called)
        if (textBuffer == null) {
            return;
        }

        if (textBuffer.length() > 0) {
            String text = textBuffer.toString();
            textBuffer.setLength(0);

            // If we're skipping elements, don't add text
            if (skipDepth > 0) {
                return;
            }

            // Check if element stack is empty
            if (elementStack.isEmpty()) {
                return;
            }

            final Node parent = appendTarget();

            // Only add text nodes to elements, not to the document root
            if (parent.getNodeType() == Node.ELEMENT_NODE) {
                // Normalize whitespace: replace sequences of whitespace characters with a single space
                // This matches HTML rendering behavior where newlines and tabs are treated as spaces
                // TODO: text = text.replaceAll("\\s+", " ");

                // Add all text nodes, including whitespace-only ones
                // This preserves spacing between elements for text extraction
                if (!text.isEmpty()) {
                    final Text textNode = document.createTextNode(text);
                    parent.appendChild(textNode);
                    if (logger.isLoggable(Level.FINEST)) {
                        logger.finest("Added text node (" + text.length() + " chars) to element: " + parent.getNodeName());
                    }
                }
            }
        }
    }

    /**
     * Returns the node to which elements below the nesting depth are appended: the outermost preserved element if
     * one is open, otherwise the open element at the nesting depth.
     */
    private Node containerBelowLimit() {
        return elementStack.get(preservedPosition > 0 ? preservedPosition : nestingDepth);
    }

    /**
     * Returns the node to which text and comments are appended. This is the current element, unless it is below the
     * nesting depth and other nodes already follow it: then appending to it would change the document order.
     */
    private Node appendTarget() {
        final Node current = elementStack.peek();
        if (nestingDepth == 0 || elementStack.size() - 1 <= nestingDepth) {
            return current;
        }
        final Node container = containerBelowLimit();
        return current == container || container.getLastChild() == current ? current : container;
    }

    // LexicalHandler implementation

    @Override
    public void startDTD(final String name, final String publicId, final String systemId) throws SAXException {
        // DTD not included in DOM tree
    }

    @Override
    public void endDTD() throws SAXException {
        // DTD not included in DOM tree
    }

    @Override
    public void startEntity(final String name) throws SAXException {
        // Entity references not included in DOM tree
    }

    @Override
    public void endEntity(final String name) throws SAXException {
        // Entity references not included in DOM tree
    }

    @Override
    public void startCDATA() throws SAXException {
        // CDATA sections handled as text
    }

    @Override
    public void endCDATA() throws SAXException {
        // CDATA sections handled as text
    }

    @Override
    public void comment(final char[] ch, final int start, final int length) throws SAXException {
        flushText();

        // If we're skipping elements, don't add comments
        if (skipDepth > 0) {
            return;
        }

        final String commentText = new String(ch, start, length);
        final Comment commentNode = document.createComment(commentText);
        if (logger.isLoggable(Level.FINER)) {
            logger.finer("Creating comment node (" + commentText.length() + " chars)");
        }

        final Node parent = appendTarget();
        try {
            parent.appendChild(commentNode);
        } catch (final org.w3c.dom.DOMException e) {
            // Handle DOM exceptions gracefully when appending comments
            final DOMStrictMode strictMode = getDOMStrictMode();
            if (strictMode == DOMStrictMode.TRUE) {
                throw new SAXException("DOM hierarchy violation: " + e.getMessage(), e);
            } else {
                // In lenient mode, skip the problematic comment
                final String message = "Could not append comment to parent <" + parent.getNodeName() + ">: " + e.getMessage();
                if (strictMode == DOMStrictMode.FALSE) {
                    // Property explicitly set to false - log as warning
                    logger.warning(message);
                } else {
                    // Property not set - log as debug
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine(message);
                    }
                }
            }
        }
    }

} // class SAXToDOMHandler

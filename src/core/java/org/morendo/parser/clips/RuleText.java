/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.parser.clips;

import org.morendo.rete.Constants;

import java.util.ArrayList;
import java.util.List;

/**
 * Lays out the conditions and actions of a rule from its tokens: each on a line of its own, and one
 * that does not fit on a line with its elements below each other. What is printed is what was
 * written, so it reads back as the same rule whatever the rule holds.
 */
final class RuleText {

    private static final int WIDTH = 79;

    /** A token, or the tokens between two parentheses; glued when no space precedes it. */
    private record Item(Token token, List<Item> group, boolean glued) {

        String line() {
            if (this.token != null) {
                return this.token.image;
            }
            return "(" + RuleText.line(this.group) + ")";
        }
    }

    private Token next;

    private Token previous;

    private final Token stop;

    private RuleText(Token first, Token last) {
        this.next = first;
        this.stop = last.next;
    }

    /**
     * The rule after its name, comment and declaration. {@code first} is the {@code defrule} token
     * and {@code last} the last one before the rule's closing parenthesis.
     */
    static String body(Token first, Token last) {
        Token start = first.next.next;
        if (start.kind == CLIPSParserConstants.STRING_LITERAL) {
            start = start.next;
        }
        List<Item> items = new RuleText(start, last).items();
        if (!items.isEmpty()
                && items.get(0).group() != null
                && !items.get(0).group().isEmpty()
                && items.get(0).group().get(0).token() != null
                && items.get(0).group().get(0).token().kind == CLIPSParserConstants.DECLARE) {
            items.remove(0);
        }
        StringBuilder buf = new StringBuilder();
        StringBuilder prefix = new StringBuilder("  ");
        for (Item item : items) {
            if (item.group() != null) {
                buf.append(prefix);
                layout(buf, item, 2, prefix.length());
                buf.append(Constants.LINEBREAK);
                prefix.setLength(2);
            } else if (item.token().kind == CLIPSParserConstants.ARROW
                    || item.token().kind == CLIPSParserConstants.LEFT_ARROW) {
                buf.append(item.token().image).append(Constants.LINEBREAK);
            } else {
                // ?f <- before a pattern
                prefix.append(item.token().image).append(' ');
            }
        }
        return buf.toString();
    }

    /** The items up to the closing parenthesis of the group being read. */
    private List<Item> items() {
        List<Item> items = new ArrayList<>();
        while (this.next != null && this.next != this.stop) {
            Token t = take();
            boolean glued = this.previous != null && adjacent(this.previous, t);
            this.previous = t;
            if (t.kind == CLIPSParserConstants.RBRACE) {
                break;
            } else if (t.kind == CLIPSParserConstants.LBRACE) {
                items.add(new Item(null, items(), glued));
            } else {
                items.add(new Item(t, null, glued));
            }
        }
        return items;
    }

    private Token take() {
        Token t = this.next;
        this.next = t.next;
        return t;
    }

    private static boolean adjacent(Token a, Token b) {
        return a.endLine == b.beginLine && a.endColumn + 1 == b.beginColumn;
    }

    /** Whether the item is written against the one before it, as the parts of ?x&:(> ?x 1) are. */
    private static boolean joined(List<Item> items, int idx) {
        Item item = items.get(idx);
        // (a)(b) are two elements
        return idx > 0
                && item.glued()
                && (items.get(idx - 1).group() == null || item.group() == null);
    }

    private static String line(List<Item> items) {
        StringBuilder buf = new StringBuilder();
        for (int idx = 0; idx < items.size(); idx++) {
            buf.append(idx == 0 || joined(items, idx) ? "" : " ").append(items.get(idx).line());
        }
        return buf.toString();
    }

    /** Writes a group that starts at a column, on one line or with its elements indented. */
    private static void layout(StringBuilder buf, Item item, int indent, int column) {
        String line = item.line();
        if (item.group() == null || column + line.length() <= WIDTH) {
            buf.append(line);
            return;
        }
        List<Item> items = item.group();
        buf.append('(');
        // the words the group starts with stay on its line, (printout t, and the first element,
        // (if (> ?x 1)
        boolean head = true;
        int at = column + 1;
        for (int idx = 0; idx < items.size(); idx++) {
            Item part = items.get(idx);
            boolean joined = idx == 0 || joined(items, idx);
            int width = part.line().length();
            if (!joined && (!head || at + 1 + width > WIDTH)) {
                head = false;
                at = indent + 2;
                buf.append(Constants.LINEBREAK).append(" ".repeat(at));
            } else if (!joined) {
                buf.append(' ');
                at++;
            }
            layout(buf, part, indent + 2, at);
            at += width;
            head &= part.group() == null;
        }
        buf.append(')');
    }
}

/*
 * Copyright 2002-2010 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete.functions.java;

import org.morendo.rete.Rete;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ClassnameResolver {

    private List<String> packages = new ArrayList<>();

    private List<String> classes = new ArrayList<>();

    /** A class name; a $ names a nested class, my.Outer$Inner (it was not valid). */
    private static final Pattern classnamePattern = Pattern.compile("([\\w$]+\\.)*([\\w$]+)");

    private static final Pattern packagePattern = Pattern.compile("([\\w$]+\\.)+\\*");

    // private Rete engine;

    public ClassnameResolver(Rete engine) {
        // this.engine = engine;
        packages.add("java.lang.*");
    }

    public void addImport(String s) throws ClassNotFoundException {
        if (classnamePattern.matcher(s).matches()) {
            classes.add(s);
        } else if (packagePattern.matcher(s).matches()) {
            packages.add(s);
        } else {
            throw new ClassNotFoundException(
                    "The import \"" + s + "\" is neither a valid class nor package name.");
        }
    }

    public Class<?> resolveClass(String name) throws ClassNotFoundException {
        if (!isValidClassname(name)) {
            throw new ClassNotFoundException("\"" + name + "\" is not a valid class name.");
        }
        List<String> possibleNames = new ArrayList<>();
        possibleNames.add(name);
        if (!isQualifiedClassname(name)) {
            for (String className : classes) {
                // matched first (group() without it threw IllegalStateException)
                Matcher matcher = classnamePattern.matcher(className);
                if (matcher.matches() && matcher.group(2).equals(name)) {
                    possibleNames.add(className);
                }
            }
            for (String packageName : packages) {
                possibleNames.add(packageName.replace("*", name));
            }
        }
        for (String possibleClassName : possibleNames) {
            Class<?> found = find(possibleClassName);
            if (found != null) {
                return found;
            }
        }
        throw new ClassNotFoundException("Class \"" + name + "\" could not be found.");
    }

    /**
     * The class, or null. A nested one is also found by the name a Java source gives it,
     * my.Outer.Inner.
     */
    private static Class<?> find(String name) {
        for (String each = name; ; ) {
            try {
                return Class.forName(each);
            } catch (ClassNotFoundException e) {
                int dot = each.lastIndexOf('.');
                if (dot < 0) {
                    return null;
                }
                each = each.substring(0, dot) + "$" + each.substring(dot + 1);
            }
        }
    }

    public boolean isValidClassname(String s) {
        Matcher matcher = classnamePattern.matcher(s);
        return matcher.matches();
    }

    public boolean isQualifiedClassname(String s) {
        return isValidClassname(s) && s.contains(".");
    }
}

/*
 * Copyright 2002-2009 Jamocha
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
package org.morendo.rete;

import org.morendo.rule.Defrule;
import org.morendo.rule.Rule;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Peter Lin
 *     <p>A module represents a set of rulesets. The concept is from CLIPS and provides a way to
 *     isolate the rule activation and pattern matching.
 */
public class Defmodule implements Module {

    /** */
    protected int id;

    /** The name of the module. A rule engine may have one or more modules with rules loaded */
    protected String name = null;

    /**
     * A simple list of the rules in this module. Before an activation is added to the module, the
     * class should check to see if the rule is in the module first.
     */
    protected Map<String, Rule> rules = null;

    /** A simple List of the activations for the given module */
    protected ActivationList activations = null;

    /**
     * The key is either the template name if it was created from the shell, or the defclass if it
     * was created from an Object.
     */
    protected Map<String, Template> deftemplates = null;

    /** we have a second HashMap that maps the class to the deftemplate instance. */
    protected Map<String, Serializable> classToDeftemplates = null;

    private int templateCount = 0;

    /** The deffacts of the module, in definition order. */
    private final Map<String, Deffacts> deffacts = new LinkedHashMap<>();

    private ClassLoader moduleClassLoader = null;

    private String workingDirectory = null;

    /** */
    public Defmodule(String name, Rete engine) {
        super();
        this.name = name;
        rules = engine.newLocalMap();
        deftemplates = engine.newLocalMap();
        classToDeftemplates = engine.newLocalMap();
        // activations = new ArrayActivationList(strat);
        activations = new LinkedActivationList();
    }

    /** Return all the activations within the module */
    public ActivationList getAllActivations() {
        return this.activations.clone();
    }

    public List<Activation> listActivations() {
        return this.activations.activations();
    }

    public void addDeffacts(Deffacts dfs) {
        this.deffacts.put(dfs.getName(), dfs);
    }

    public Deffacts getDeffacts(String name) {
        return this.deffacts.get(name);
    }

    public Collection<Deffacts> getAllDeffacts() {
        return this.deffacts.values();
    }

    public Deffacts removeDeffacts(String name) {
        return this.deffacts.remove(name);
    }

    /**
     * When the focus is changed, fireActivations should be called to make sure any activations in
     * the module are processed.
     */
    public synchronized int getActivationCount() {
        return this.activations.size();
    }

    /**
     * The method should get the agenda and use it to add the new activation to the agenda
     *
     * @param actv
     */
    public void addActivation(Activation actv) {
        this.activations.addActivation(actv);
    }

    /**
     * Remove an activation from the list
     *
     * @param actv
     * @return
     */
    public Activation removeActivation(Activation actv) {
        return this.activations.removeActivation(actv);
    }

    /**
     * The current implementation will remove the first activation and return it. If there's no more
     * activations, the method return null;
     */
    public Activation nextActivation(Rete engine) {
        Activation act = this.activations.nextActivation();
        if (act instanceof LinkedActivation linkedActivation) {
            (linkedActivation).remove(engine);
        }
        return act;
    }

    /**
     * Return the name of the module
     *
     * @return
     */
    public String getModuleName() {
        return this.name;
    }

    /**
     * When clear is called, the module needs to clear all the internal lists for rules and
     * activations. The handle to Rete should not be nulled.
     */
    public void clear() {
        this.activations.clear();
        Iterator<Rule> itr = this.rules.values().iterator();
        while (itr.hasNext()) {
            Defrule rl = (Defrule) itr.next();
            rl.clear();
        }
        this.rules.clear();
        this.deftemplates.clear();
        this.classToDeftemplates.clear();
        this.deffacts.clear();
    }

    /** Add a compiled rule to the module */
    public void addRule(Rule rl) {
        this.rules.put(rl.getName(), rl);
    }

    public void removeAllRules(Rete engine, WorkingMemory mem) {
        // removeRule takes the rule out of the map, so iterate over a copy
        for (Rule rl : new java.util.ArrayList<>(this.rules.values())) {
            this.removeRule(rl, engine, mem);
        }
    }

    /**
     * Remove a rule from this module. The rule's terminal node is detached, then every node of the
     * network that no longer leads anywhere is taken out: the rule's own joins and sub-networks go,
     * and a node another rule still uses keeps its other successors and stays. A node leads
     * somewhere when one of its successors does, or it is the end of another rule, or it is a
     * {@link RightInputAdapter} whose target join does (an adapter feeds its target through a
     * field, not as a successor, so on successors alone the adapters of another rule's forall or
     * not/and would look dead). This needs no knowledge of how the rule was compiled, so it holds
     * for every kind of conditional element and for nodes shared between rules.
     */
    public void removeRule(Rule rl, Rete engine, WorkingMemory mem) {
        // one that failed to compile is taken apart here too, but was never added
        boolean added = this.rules.get(rl.getName()) == rl;
        this.rules.remove(rl.getName());
        TerminalNode terminal = rl.getTerminalNode();
        List<ObjectTypeNode> roots = new ArrayList<>();
        for (Object otn : engine.getRootNode().getObjectTypeNodes().values()) {
            // the rule network only: queries keep their own networks
            if (otn instanceof ObjectTypeNode typeNode) {
                roots.add(typeNode);
            }
        }
        Set<BaseNode> visited = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (ObjectTypeNode typeNode : roots) {
            detach(typeNode, terminal, visited);
        }
        Map<BaseNode, Boolean> live = new IdentityHashMap<>();
        visited.clear();
        for (ObjectTypeNode typeNode : roots) {
            prune(typeNode, live, visited, mem);
        }
        if (terminal != null) {
            mem.removeNodeMemories(terminal);
        }
        // and the activations it already has would still fire
        for (Activation act : this.activations.activations()) {
            if (act.getRule() == rl) {
                this.activations.removeActivation(act);
            }
        }
        if (added) {
            engine.ruleGone(rl);
        }
    }

    /** Takes the terminal node out of the successors of every node below node. */
    private static void detach(BaseNode node, TerminalNode terminal, Set<BaseNode> visited) {
        for (Object next : node.getSuccessorNodes().clone()) {
            BaseNode child = (BaseNode) next;
            if (child == terminal) {
                node.removeNode(child);
            } else if (visited.add(child)) {
                detach(child, terminal, visited);
            }
        }
    }

    /** Takes out of the successors below node every successor that leads nowhere. */
    private static void prune(
            BaseNode node, Map<BaseNode, Boolean> live, Set<BaseNode> visited, WorkingMemory mem) {
        for (Object next : node.getSuccessorNodes().clone()) {
            BaseNode child = (BaseNode) next;
            if (!leadsSomewhere(child, live)) {
                node.removeNode(child);
                mem.removeNodeMemories(child);
            } else if (visited.add(child)) {
                prune(child, live, visited, mem);
            }
        }
    }

    /**
     * True when node is the end of a rule, leads to one through its successors, or is an adapter
     * whose target does. The left input adapter of the initial fact is made with its type node and
     * is looked up by later rules, so it always stays.
     */
    private static boolean leadsSomewhere(BaseNode node, Map<BaseNode, Boolean> live) {
        Boolean known = live.get(node);
        if (known != null) {
            return known;
        }
        // a cycle through adapters leads nowhere unless something else on it does
        live.put(node, Boolean.FALSE);
        boolean result = node instanceof TerminalNode || node instanceof IFLIANode;
        if (!result && node instanceof RightInputAdapter adapter) {
            result = leadsSomewhere(adapter.getTarget(), live);
        }
        if (!result) {
            for (Object next : node.getSuccessorNodes()) {
                if (leadsSomewhere((BaseNode) next, live)) {
                    result = true;
                    break;
                }
            }
        }
        live.put(node, result);
        return result;
    }

    /**
     * If the module already contains the rule, it will return true. The lookup uses the rule name,
     * so rule names are distinct within a single module. The same rule name may be used in multiple
     * modules.
     */
    public boolean containsRule(Rule rl) {
        return this.rules.containsKey(rl.getName());
    }

    /** implementation returns the Values of the HashMap */
    public Collection<Rule> getAllRules() {
        return this.rules.values();
    }

    /** implementation returns HashMap.size() */
    public int getRuleCount() {
        return this.rules.size();
    }

    /** The key is either the Defclass or a string name */
    public boolean containsTemplate(Object key) {
        if (key instanceof Defclass dc) {
            return this.classToDeftemplates.containsKey(dc.getClassObject().getName());
        } else {
            return this.deftemplates.containsKey(key);
        }
    }

    /**
     * implementation looks up the template and assumes the key is the classname or the user define
     * name.
     */
    public Template getTemplate(Defclass key) {
        Template templ = this.deftemplates.get(key.getClassObject().getName());
        if (templ == null) {
            templ = (Template) this.classToDeftemplates.get(key.getClassObject().getName());
        }
        return templ;
    }

    public Template getTemplate(String key) {
        return this.deftemplates.get(key);
    }

    /** find a parent template using the string template name */
    public Template findParentTemplate(String key) {
        Deftemplate tmpl = null;
        Iterator<String> itr = this.deftemplates.keySet().iterator();
        while (itr.hasNext()) {
            Object keyval = itr.next();
            Deftemplate entry = (Deftemplate) this.deftemplates.get(keyval);
            if (entry.getName().equals(key)) {
                tmpl = entry;
                break;
            }
        }
        return tmpl;
    }

    /**
     * The implementation will use either the defclass or the template name for the key. The
     * templates are stored in a HashMap.
     */
    public void addTemplate(Template temp, Rete engine, WorkingMemory mem) {
        if (!this.deftemplates.containsKey(temp.getName())) {
            // we have to set the template's module
            if (temp.getClassName() != null) {
                this.deftemplates.put(temp.getName(), temp);
                this.classToDeftemplates.put(temp.getClassName(), temp);
                this.templateCount++;
            } else {
                this.deftemplates.put(temp.getName(), temp);
                this.templateCount++;
            }
            ObjectTypeNode otn = new ObjectTypeNode(engine.nextNodeId(), temp, engine);
            mem.getRuleCompiler().addObjectTypeNode(otn);
        }
    }

    /**
     * implementation will remove the template from the HashMap and it will remove the
     * ObjectTypeNode from the network.
     */
    public void removeTemplate(Template temp, Rete engine, WorkingMemory mem) {
        this.deftemplates.remove(temp.getName());
        if (temp.getClassName() != null) {
            this.classToDeftemplates.remove(temp.getClassName());
        }
        ObjectTypeNode otn = mem.getRuleCompiler().getObjectTypeNode(temp);
        mem.getRuleCompiler().removeObjectTypeNode(otn);
    }

    /**
     * Method returns the entrySet of the HashMap containing the Deftemplates. Because of how we map
     * the deftemplates, the number of entries will not correspond to the number of actual
     * deftemplates
     */
    public Collection<Template> getTemplates() {
        return this.deftemplates.values();
    }

    public int getTemplateCount() {
        return this.templateCount;
    }

    /** implementation looks up the rule in the HashMap */
    public List<Rule> findRules(String name) {
        List<Rule> found = new ArrayList<>();
        Rule exact = this.rules.get(name);
        if (exact != null) {
            found.add(exact);
            return found;
        }
        for (Rule rule : this.rules.values()) {
            if (rule instanceof Defrule member && name.equals(member.getOrGroup())) {
                found.add(rule);
            }
        }
        return found;
    }

    public Rule findRule(String name) {
        return this.rules.get(name);
    }

    /** Call the method with true to turn on lazy agenda. Call with false to turn it off. */
    public void setLazy(boolean lazy) {
        this.activations.setLazy(lazy);
    }

    public void setStrategy(Strategy strat) {
        this.activations.setStrategy(strat);
    }

    public Strategy getStrategy() {
        return this.activations.getStrategy();
    }

    /**
     * A class loader over the module's working directory, made when first needed: this is where
     * generated macro classes are loaded from.
     */
    public ClassLoader getModuleClassLoader() {
        if (this.moduleClassLoader == null) {
            try {
                URL[] urls = new URL[] {new File(getWorkingDirectory()).toURI().toURL()};
                this.moduleClassLoader = new URLClassLoader(urls, getClass().getClassLoader());
            } catch (MalformedURLException e) {
                throw new IllegalStateException(e);
            }
        }
        return this.moduleClassLoader;
    }

    /**
     * The directory for files generated on the module's behalf, created on first use under the
     * directory named by the morendo.workdir property, or under the JVM's temporary directory.
     */
    public String getWorkingDirectory() {
        if (this.workingDirectory == null) {
            String base =
                    System.getProperty(
                            Constants.WORKING_DIRECTORY_PROPERTY,
                            System.getProperty("java.io.tmpdir") + File.separator + "morendo");
            Path dir = Path.of(base, this.name);
            try {
                // engines on other threads may be creating it at this moment, which failed here
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new IllegalStateException("cannot create " + dir, e);
            }
            this.workingDirectory = dir.toString();
        }
        return this.workingDirectory;
    }
}

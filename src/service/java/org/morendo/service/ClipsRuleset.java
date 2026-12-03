package org.morendo.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.parser.clips.CLIPSParser;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Function;
import org.morendo.rule.Defrule;

public class ClipsRuleset implements Ruleset {

    private transient Logger log = null;
    private String contents;
    private String URL;

    public ClipsRuleset() {
        super();
        log = LogManager.getLogger(ClipsRuleset.class);
    }

    public String getContents() {
        return contents;
    }

    public void setContents(String contents) {
        this.contents = contents;
    }

    /** for clips rulesets, the URL is the location where the ruleset file is located. */
    public String getURL() {
        return URL;
    }

    public void setURL(String url) {
        URL = url;
    }

    /**
     * Since the batch function in Jamocha handles http, and file, there's no need to write a whole
     * new implementation.
     */
    public boolean loadRuleset(org.morendo.rete.Rete engine) {
        if (log == null) {
            log = LogManager.getLogger(ClipsRuleset.class);
        }
        // true only when the whole source was read and ran: a missing file or a parse error is
        // a failure (batch printed it and this answered true)
        if (this.URL != null) {
            try (java.io.Reader reader =
                    new java.io.InputStreamReader(
                            org.morendo.rete.util.IOUtilities.open(this.URL),
                            java.nio.charset.StandardCharsets.UTF_8)) {
                return parse(engine, reader);
            } catch (java.io.IOException e) {
                log.error("ruleset " + this.URL + ": " + e, e);
                return false;
            }
        } else if (this.contents != null) {
            return parse(engine, new java.io.StringReader(this.contents));
        }
        return false;
    }

    private boolean parse(org.morendo.rete.Rete engine, java.io.Reader reader) {
        CLIPSParser parser = new CLIPSParser(engine, reader);
        Object expr = null;
        try {
            while ((expr = parser.basicExpr()) != null) {
                if (expr instanceof Defrule rl) {
                    engine.getRuleCompiler().addRule(rl);
                } else if (expr instanceof Deftemplate dft) {
                    engine.getCurrentFocus().addTemplate(dft, engine, engine.getWorkingMemory());
                } else if (expr instanceof Function fnc) {
                    fnc.executeFunction(engine, null);
                }
            }
            return true;
        } catch (Exception | org.morendo.parser.clips.TokenMgrError e) {
            log.error("ruleset " + (this.URL != null ? this.URL : "(contents)") + ": " + e, e);
            return false;
        }
    }

    public boolean reloadRuleset(org.morendo.rete.Rete engine) {
        boolean reload = false;
        engine.clearRules();
        reload = this.loadRuleset(engine);
        return reload;
    }
}

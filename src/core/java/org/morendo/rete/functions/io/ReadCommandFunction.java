package org.morendo.rete.functions.io;

import org.morendo.messagerouter.MessageRouter;
import org.morendo.messagerouter.MessageRouter.CommandObject;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

public class ReadCommandFunction implements Function {

    /** */
    public static final String READ_COMMAND = "read-command";

    public ReadCommandFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // the next command waiting from the channel running this one, or nil when none waits
        MessageRouter router = engine.getMessageRouter();
        String channel = router.executingChannelId();
        CommandObject command = channel == null ? null : router.takeCommand(channel);
        Object returnObject =
                command == null || command.command() == null
                        ? org.morendo.rete.Symbol.NIL
                        : command.command();
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.OBJECT, returnObject);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return READ_COMMAND;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {Object.class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(read-command)\n the next command queued on the message router.";
    }
}

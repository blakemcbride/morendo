package org.morendo.rete.functions.list;

import org.morendo.rete.Function;
import org.morendo.rete.FunctionGroup;
import org.morendo.rete.Rete;

import java.util.ArrayList;
import java.util.List;

public class ListFunctions implements FunctionGroup {

    /** */
    private ArrayList<Function> funcs = new ArrayList<>();

    public ListFunctions() {
        super();
    }

    public String getName() {
        return ListFunctions.class.getSimpleName();
    }

    public List<Function> listFunctions() {
        return funcs;
    }

    public void loadFunctions(Rete engine) {
        BottomFunction btm = new BottomFunction();
        funcs.add(btm);
        engine.declareFunction(btm);
        TopFunction top = new TopFunction();
        funcs.add(top);
        engine.declareFunction(top);
        // list modification functions
        CreateMSlotFunction cms = new CreateMSlotFunction();
        funcs.add(cms);
        engine.declareFunction(cms);
        DeleteRangeFunction drf = new DeleteRangeFunction();
        funcs.add(drf);
        engine.declareFunction(drf);
        // insert function
        InsertValueFunction insert = new InsertValueFunction();
        funcs.add(insert);
        engine.declareFunction(insert);
        // length function
        LengthFunction length = new LengthFunction();
        funcs.add(length);
        engine.declareFunction(length);
        // CLIPS 6.4 also names it length
        try {
            engine.declareFunction("length", length);
        } catch (org.morendo.rete.exception.FunctionException e) {
            throw new IllegalStateException(e);
        }
        // (expand$ <list>): a call's argument list takes the fields in its place
        // (ParameterUtils.expandArguments); called alone it is the list
        org.morendo.rete.functions.SimpleFunction expand =
                new org.morendo.rete.functions.SimpleFunction(
                        org.morendo.rete.ParameterUtils.EXPAND,
                        org.morendo.rete.ValueType.ARRAY,
                        "(expand$ <list>)\n In a call's arguments, the fields of the list.",
                        (e, p) -> {
                            if (p.length != 1) {
                                throw new IllegalArgumentException("expand$: expected one list");
                            }
                            return p[0].getValue(e, org.morendo.rete.ValueType.OBJECT);
                        });
        funcs.add(expand);
        engine.declareFunction(expand);
        // member test function
        MemberTestFunction mbrtest = new MemberTestFunction();
        funcs.add(mbrtest);
        engine.declareFunction(mbrtest);
        // nth function
        NthFunction nth = new NthFunction();
        funcs.add(nth);
        engine.declareFunction(nth);
        MapContainsFunction mapct = new MapContainsFunction();
        funcs.add(mapct);
        engine.declareFunction(mapct);
        CreateSetFunction cset = new CreateSetFunction();
        funcs.add(cset);
        engine.declareFunction(cset);
        SetContainsFunction setct = new SetContainsFunction();
        funcs.add(setct);
        engine.declareFunction(setct);
        EagerSetContainsFunction esetct = new EagerSetContainsFunction();
        funcs.add(esetct);
        engine.declareFunction(esetct);
        // First function
        FirstFunction first = new FirstFunction();
        funcs.add(first);
        engine.declareFunction(first);
        // rest function
        RestFunction rest = new RestFunction();
        funcs.add(rest);
        engine.declareFunction(rest);
        // explode function
        ExplodeFunction explode = new ExplodeFunction();
        funcs.add(explode);
        engine.declareFunction(explode);
        // Implode function
        ImplodeFunction implode = new ImplodeFunction();
        funcs.add(implode);
        engine.declareFunction(implode);
        UnionFunction union = new UnionFunction();
        engine.declareFunction(union);
        funcs.add(union);
        IntersectionFunction intersection = new IntersectionFunction();
        engine.declareFunction(intersection);
        funcs.add(intersection);
        SubsetpFunction subsetp = new SubsetpFunction();
        funcs.add(subsetp);
        engine.declareFunction(subsetp);
        for (Function f :
                new Function[] {
                    new SubseqFunction(), new ReplaceFunction(), new DeleteMemberFunction()
                }) {
            engine.declareFunction(f);
            funcs.add(f);
        }
    }
}

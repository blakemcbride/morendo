package org.morendo.rete;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The memory of a {@link MultifieldNode}: the segmentations it passed on (its alpha memory, which
 * replays them to a new successor) and, for each fact, the segmentations made of it, which a
 * retract takes back.
 */
final class MultifieldMemory extends AlphaMemoryImpl {

    private final Map<Fact, List<MultifieldFact>> byFact = new LinkedHashMap<>();

    MultifieldMemory(String name, Rete engine) {
        super(name, engine);
    }

    List<MultifieldFact> segments(Fact fact) {
        return this.byFact.get(fact);
    }

    void put(Fact fact, List<MultifieldFact> made) {
        this.byFact.put(fact, made);
        for (MultifieldFact m : made) {
            addPartialMatch(m);
        }
    }

    List<MultifieldFact> remove(Fact fact) {
        List<MultifieldFact> made = this.byFact.remove(fact);
        if (made != null) {
            for (MultifieldFact m : made) {
                removePartialMatch(m);
            }
        }
        return made;
    }

    @Override
    public void clear() {
        super.clear();
        this.byFact.clear();
    }
}

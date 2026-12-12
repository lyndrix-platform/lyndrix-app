package de.famfeser.lyndrix.g0.items;

import java.util.Collections;
import java.util.List;

/** One row of the G0 list: what it checks, what to do, what it cannot prove, and its test buttons. */
public abstract class G0Item {

    private final String id;
    private final String title;

    protected G0Item(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public final String id() {
        return id;
    }

    public final String title() {
        return title;
    }

    /** True when this build contains a test for the item. */
    public boolean inBuild() {
        return true;
    }

    /** True when results arrive on their own (push messages), so the screen redraws now and then. */
    public boolean autoRefresh() {
        return false;
    }

    /** False for a decision item: the design asks for a recorded decision, not for a measured pass. */
    public boolean hasVerdict() {
        return true;
    }

    /** What the design asks and what this screen measures. */
    public abstract String description();

    /** Numbered tester steps. */
    public abstract String steps();

    /** What a pass on this screen does not show. */
    public abstract String limits();

    /** Test body of a button; a plain interface because java.util.function needs API 24. */
    protected interface Body {
        void run(ItemHost host);
    }

    protected static TestAction action(String label, Body body) {
        return new TestAction() {
            @Override
            public String label() {
                return label;
            }

            @Override
            public void run(ItemHost host) {
                body.run(host);
            }
        };
    }

    public List<TestAction> actions() {
        return Collections.emptyList();
    }

    /** Item that exists in the design but has no test in this build. */
    static final class NotInBuild extends G0Item {
        private final String what;

        NotInBuild(String id, String title, String what) {
            super(id, title);
            this.what = what;
        }

        @Override
        public boolean inBuild() {
            return false;
        }

        @Override
        public String description() {
            return what + "\n\nNot in this build. It follows in the next G0 build; see docs/g0/CHECKLIST.md.";
        }

        @Override
        public String steps() {
            return "";
        }

        @Override
        public String limits() {
            return "";
        }
    }
}

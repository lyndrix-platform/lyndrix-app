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

    /** What the design asks and what this screen measures. */
    public abstract String description();

    /** Numbered tester steps. */
    public abstract String steps();

    /** What a pass on this screen does not show. */
    public abstract String limits();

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

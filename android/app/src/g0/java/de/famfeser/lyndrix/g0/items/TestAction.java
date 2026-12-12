package de.famfeser.lyndrix.g0.items;

/** One button on an item screen. {@link #run} starts the work and returns at once. */
public interface TestAction {

    String label();

    /** Called on the main thread. Long work must move off it and report through the host. */
    void run(ItemHost host);
}

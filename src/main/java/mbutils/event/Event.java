package mbutils.event;

/**
 * What {@link mbutils.MbUtils#listen} can listen to. The names are NeoForge's, also the getters on records, so that modules only
 * differ in their imports between the two versions of the mod. These classes stay when the live link replaces the rest.
 */
public interface Event {
    /** Then later listeners don't get it either. */
    default boolean isCanceled() {
        return false;
    }

    abstract class Cancelable implements Event {
        private boolean canceled;

        public void setCanceled(boolean canceled) {
            this.canceled = canceled;
        }

        @Override
        public boolean isCanceled() {
            return canceled;
        }
    }
}

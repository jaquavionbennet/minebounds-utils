package mbutils.event;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

public interface ScreenEvent {
    /** Before anything happens to the current screen. Not for going back to the game. */
    final class Opening extends Event.Cancelable {
        private final Screen current;
        private Screen next;

        public Opening(Screen current, Screen next) {
            this.current = current;
            this.next = next;
        }

        public Screen getCurrentScreen() {
            return current;
        }

        public Screen getNewScreen() {
            return next;
        }

        public void setNewScreen(Screen next) {
            this.next = next;
        }
    }

    interface Init {
        /** Also after the window's size changed or the screen made its widgets anew. */
        record Post(Screen getScreen) implements Event {
            public void addListener(AbstractWidget widget) {
                getScreen.addRenderableWidget(widget);
            }
        }
    }

    interface Render {
        record Post(Screen getScreen, GuiGraphicsExtractor getGuiGraphics) implements Event {}
    }

    interface KeyPressed {
        final class Pre extends On {
            private final KeyEvent key;

            public Pre(Screen screen, KeyEvent key) {
                super(screen);
                this.key = key;
            }

            public KeyEvent getKeyEvent() {
                return key;
            }
        }

        /** Only if neither a listener nor the screen used the key. */
        record Post(Screen getScreen, KeyEvent getKeyEvent) implements Event {}
    }

    interface CharacterTyped {
        final class Pre extends On {
            private final CharacterEvent character;

            public Pre(Screen screen, CharacterEvent character) {
                super(screen);
                this.character = character;
            }

            public CharacterEvent getCharacterEvent() {
                return character;
            }
        }
    }

    interface MouseButtonPressed {
        final class Pre extends On {
            private final MouseButtonEvent click;

            public Pre(Screen screen, MouseButtonEvent click) {
                super(screen);
                this.click = click;
            }

            public MouseButtonEvent getMouseButtonEvent() {
                return click;
            }

            public double getMouseX() {
                return click.x();
            }

            public double getMouseY() {
                return click.y();
            }

            public int getButton() {
                return click.button();
            }
        }
    }

    interface MouseScrolled {
        final class Pre extends On {
            private final double x, y, by;

            public Pre(Screen screen, double x, double y, double by) {
                super(screen);
                this.x = x;
                this.y = y;
                this.by = by;
            }

            public double getMouseX() {
                return x;
            }

            public double getMouseY() {
                return y;
            }

            public double getScrollDeltaY() {
                return by;
            }
        }
    }

    /** Canceled: the screen doesn't get it. */
    abstract class On extends Event.Cancelable {
        private final Screen screen;

        On(Screen screen) {
            this.screen = screen;
        }

        public Screen getScreen() {
            return screen;
        }
    }
}

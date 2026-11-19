package mizzen.examples;

import mizzen.app.TUIApp;
import mizzen.components.CollapsiblePanel;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.scroll.ScrollView;

/**
 * A screen of fixed size - the terminal's - where one part, the log, takes the rows the others leave. Opening the
 * fold takes its rows from the log; when the fold needs more than the log has, it gets only the rows left
 * (squeezeToFit) and its output scrolls in a ScrollView, a scroll pane with no border and a bar only while needed.
 * The status line stays on the last row throughout.
 * <pre>
 *     Deploy webshop
 *     ✓ ping   ✓ build   ▶ copy   · restart   · check
 *     ┌──────────────────────────────────────────────(-)┐
 *     │copying assets/app.js                            █│
 *     │copying assets/app.css                           ░│
 *     └──────────────────────────────────────────────────┘
 *     ┌ Log ─────────────────────────────────────────────┐   (no rows left for it: the fold has them)
 *     copying 7 of 24
 * </pre>
 * Things to try: TAB to (+) and press ENTER or SPACE to open the fold; TAB into the output and scroll it with UP,
 * DOWN, PgUp and PgDn, or drag its bar; close the fold - the log gets its rows back. Make the terminal smaller or
 * larger: the log follows.
 */
public class ScrollViewDemo {

    public static void main(String[] args) throws Exception {

        new TUIApp(args)
        .setEmptyChar(' ')
        .setDefaultMainApplicationPanel()
        .setOnReadyStart((tApp) -> {

            VerticalPanel output = new VerticalPanel();
            String[] files = { "index.html", "app.js", "app.css", "logo.svg", "fonts/inter.woff2", "img/hero.jpg",
                               "img/cart.png", "api/orders.php", "api/stock.php", "config/shop.ini" };
            for (int i = 0; i < 24; i++) {
                output.addText(String.format("copying %-22s %3d KB", files[i % files.length], 4 + (i * 37) % 180));
            }
            CollapsiblePanel fold = new CollapsiblePanel("Output (24 files)", new ScrollView(output));

            VerticalPanel log = new VerticalPanel();
            log.setBorder(true);
            log.setTitle("Log");
            log.addText("10:02:11 ping web-01: ok");
            log.addText("10:02:14 build 4.2.1: ok");
            log.addText("10:02:40 copy: started");

            VerticalPanel screen = new VerticalPanel();
            screen.add(new TextComponent("Deploy webshop"));
            screen.add(new TextComponent("✓ ping   ✓ build   ▶ copy   · restart   · check"));
            screen.add(fold);
            screen.add(log);
            screen.add(new TextComponent("copying 7 of 24"));
            screen.onResizeExpandDown(log).squeezeToFit();     // the log takes the rows left; the fold, if it needs more
            screen.onResizeExpandRight(log);

            Composite main = (Composite) tApp.getMainApplicationPanel();
            main.add(screen);
            main.onResizeExpandDownAndRight(screen);
        })
        .start();
    }
}

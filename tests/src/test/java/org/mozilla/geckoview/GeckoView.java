package org.mozilla.geckoview;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

/**
 * Stands in for the engine's page view in the harness.
 *
 * <p>The shell finds the page by the field's type name, so the name is what matters here;
 * the class itself only has to be a view.</p>
 */
public class GeckoView extends View {

    private Object session;
    private int verticalClipping;
    private int dynamicToolbarMaxHeight;

    public GeckoView(Context context) {
        super(context);
    }

    /** The shell asks the page for its session by this name. Null until a test sets one. */
    public Object getSession() {
        return session;
    }

    public void setSession(Object session) {
        this.session = session;
    }

    public void setVerticalClipping(int clippingHeight) {
        verticalClipping = clippingHeight;
    }

    public void setDynamicToolbarMaxHeight(int height) {
        dynamicToolbarMaxHeight = height;
        verticalClipping = 0;
    }

    public int verticalClippingForTest() {
        return verticalClipping;
    }

    /** Gecko answers later with a bitmap of the page. The harness answers at once. */
    public GeckoResult<Bitmap> capturePixels() {
        int width = Math.max(1, getWidth());
        int height = Math.max(1, getHeight());
        Bitmap shot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        draw(new Canvas(shot));
        return GeckoResult.fromValue(shot);
    }
}

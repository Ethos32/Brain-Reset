package com.ethos32.brainreset;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.BitmapFactory;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AppSmokeTest {
    private ActivityScenario<MainActivity> scenario;
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    @Before public void openApp() throws Exception {
        scenario = ActivityScenario.launch(MainActivity.class);
        waitForPage();
        js("localStorage.clear();state={days:{},name:''};day=1;render();return true");
    }

    @After public void closeApp() {
        if (scenario != null) scenario.close();
    }

    private String js(String script) throws Exception {
        CountDownLatch result = new CountDownLatch(1);
        AtomicReference<String> value = new AtomicReference<>();
        scenario.onActivity(activity -> activity.web.evaluateJavascript(
            "(()=>{" + script + "})()", output -> { value.set(output); result.countDown(); }));
        assertTrue("JavaScript callback timed out", result.await(30, TimeUnit.SECONDS));
        return value.get();
    }

    private void waitForPage() throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            if ("true".equals(js("return typeof render==='function' && document.querySelectorAll('#tasks input').length===10"))) return;
            Thread.sleep(100);
        }
        fail("The offline app did not load");
    }

    @Test public void tasksPersistAndSyncWidget() throws Exception {
        assertEquals("30", js("return document.querySelectorAll('#days button').length"));
        assertEquals("0", js("return stats().n"));
        js("for(let d=1;d<=30;d++){document.querySelectorAll('#days button')[d-1].click();for(let t=0;t<10;t++)document.querySelectorAll('#tasks input')[t].click()}return true");
        assertEquals("300", js("return stats().n"));
        assertEquals("30", js("return stats().active"));
        assertEquals("100", js("return stats().p"));
        instrumentation.waitForIdleSync();
        Context context = instrumentation.getTargetContext();
        assertEquals(300, context.getSharedPreferences("garden_widget",0).getInt("n",-1));
        assertEquals(30, context.getSharedPreferences("garden_widget",0).getInt("days",-1));
        assertEquals(180, GardenWidget.tree(300).getWidth());
        assertEquals(200, GardenWidget.tree(0).getHeight());
        js("state.name='حديقتي';save();return true");
        scenario.recreate();
        waitForPage();
        assertEquals("300", js("return stats().n"));
        assertEquals("\"حديقتي\"", js("return document.getElementById('nickname').value"));
    }

    @Test public void timerAndGrowthCardWork() throws Exception {
        assertEquals("\"25:00\"", js("return document.getElementById('clock').textContent"));
        js("document.getElementById('duration').value='5';document.getElementById('duration').dispatchEvent(new Event('change'));document.getElementById('start').click();return true");
        assertEquals("\"إيقاف مؤقت\"", js("return document.getElementById('start').textContent"));
        js("document.getElementById('start').click();return true");
        assertEquals("\"استئناف\"", js("return document.getElementById('start').textContent"));
        js("document.getElementById('reset').click();return true");
        assertEquals("\"05:00\"", js("return document.getElementById('clock').textContent"));
        js("document.getElementById('cardRatio').value='1920';document.getElementById('cardRatio').dispatchEvent(new Event('change'));return true");
        assertEquals("1920", js("return document.getElementById('sharePreview').height"));
        assertEquals("true", js("return document.getElementById('sharePreview').toDataURL('image/png').startsWith('data:image/png;base64,')"));
    }

    @Test public void nativeSaveAndShareAreInvoked() throws Exception {
        IntentFilter saveFilter = new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
        saveFilter.addCategory(Intent.CATEGORY_OPENABLE);
        saveFilter.addDataType("image/png");
        Instrumentation.ActivityMonitor save = instrumentation.addMonitor(
            saveFilter, new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null), true);
        try {
            js("document.getElementById('download').click();return true");
            waitForMonitor(save);
        } finally { instrumentation.removeMonitor(save); }
        Instrumentation.ActivityMonitor share = instrumentation.addMonitor(
            new IntentFilter(Intent.ACTION_CHOOSER), new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null), true);
        try {
            js("document.getElementById('share').click();return true");
            waitForMonitor(share);
            File card = new File(instrumentation.getTargetContext().getCacheDir(),"cards/brain-reset.png");
            assertTrue(card.isFile());
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(card.getAbsolutePath(), options);
            assertEquals(1080, options.outWidth);
            assertEquals(1080, options.outHeight);
        } finally { instrumentation.removeMonitor(share); }
    }

    private void waitForMonitor(Instrumentation.ActivityMonitor monitor) throws Exception {
        for (int attempt=0; attempt<100 && monitor.getHits()==0; attempt++) Thread.sleep(100);
        assertTrue("Expected Android save/share intent was not launched",monitor.getHits()>0);
    }
}

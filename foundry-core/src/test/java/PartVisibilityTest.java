import org.junit.Test;
import static org.junit.Assert.*;
import com.asterion.foundry.PartVisibility;
public class PartVisibilityTest {
    @Test public void part64DoesNotAliasPart0() {
        PartVisibility state=new PartVisibility(256);
        state.set(64,false);state.set(255,false);
        assertTrue(state.visible(0));assertFalse(state.visible(64));assertFalse(state.visible(255));
        assertTrue(state.visible(63));assertTrue(state.visible(191));
        boolean[] frozen=state.snapshot();state.set(64,true);
        assertTrue(frozen[64]);assertTrue(state.visible(64));assertFalse(state.visible(255));
    }
}

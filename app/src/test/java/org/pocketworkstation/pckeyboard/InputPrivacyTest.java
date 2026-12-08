package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import org.junit.Test;

public class InputPrivacyTest {
    @Test public void globalSwitchCanOnlyRestrictLearning() {
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT, 0, true));
        assertTrue(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT, 0, false));
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT,
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, false));
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD, 0, false));
    }

    @Test public void pinyinConversionDoesNotOverridePasswordOrStructuredFields() {
        assertTrue(InputPrivacy.allowsPinyin(InputType.TYPE_CLASS_TEXT));
        assertTrue(InputPrivacy.allowsPinyin(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS}) {
            assertFalse(InputPrivacy.allowsPinyin(InputType.TYPE_CLASS_TEXT | variation));
        }
        assertFalse(InputPrivacy.allowsPinyin(InputType.TYPE_CLASS_NUMBER));
        assertTrue(InputPrivacy.allowsPinyin(0));
    }

    @Test public void textToolsRejectPasswordAndPrivateEditors() {
        assertTrue(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT, 0));
        assertTrue(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0));
        assertTrue(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT,
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
        assertFalse(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD, 0));
        assertFalse(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0));
        assertFalse(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0));
        assertFalse(InputPrivacy.allowsTextTools(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0));
        assertTrue(InputPrivacy.allowsTextTools(0, 0));
    }

    @Test public void terminalIsManualOnlyAndCannotAutomaticallyCaptureOrLearn() {
        assertTrue(InputPrivacy.internalComposition(0));
        assertFalse(InputPrivacy.internalComposition(InputType.TYPE_CLASS_TEXT));
        assertTrue(InputPrivacy.allowsClipboardCapture(InputType.TYPE_CLASS_TEXT, 0));
        assertFalse(InputPrivacy.allowsClipboardCapture(0, 0));
        assertFalse(InputPrivacy.allowsClipboardCapture(InputType.TYPE_CLASS_TEXT,
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
        assertFalse(InputPrivacy.allowsClipboardCapture(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD, 0));
        assertFalse(InputPrivacy.allowsLearning(0, 0, false));
    }

    @Test public void ordinaryTextAllowsLearning() {
        assertTrue(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE));
    }

    @Test public void privateTextDoesNotAllowLearningWithOtherFlagsPresent() {
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT,
                EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
    }

    @Test public void passwordVariantsNeverAllowLearning() {
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD}) {
            assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT | variation, 0));
        }
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0));
    }

    @Test public void noEditorAndNoSuggestionsDoNotAllowLearning() {
        assertFalse(InputPrivacy.allowsLearning(0, 0));
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0));
    }

    @Test public void permissionIsEvaluatedIndependentlyForEachEditor() {
        assertTrue(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT, 0));
        assertFalse(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT,
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
        assertTrue(InputPrivacy.allowsLearning(InputType.TYPE_CLASS_TEXT, 0));
    }
}

package org.pocketworkstation.pckeyboard;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.inputmethod.EditorInfo;

import lu.knaff.alain.son_of_hacker.R;

public class SymbolSequencePreference extends EditTextPreference {
    public SymbolSequencePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        getEditText().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        getEditText().setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        getEditText().setSingleLine(true);
    }

    @Override
    protected void showDialog(Bundle state) {
        super.showDialog(state);
        getEditText().setError(null);
        AlertDialog dialog = (AlertDialog) getDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = getEditText().getText().toString();
            try {
                PopupSymbols.parse(value, PopupSymbols.COMMA_KEY.equals(getKey()));
            } catch (IllegalArgumentException e) {
                getEditText().setError(getContext().getString(R.string.popup_symbols_invalid,
                        PopupSymbols.COMMA_KEY.equals(getKey()) ? 13 : 14));
                return;
            }
            if (callChangeListener(value)) setText(value);
            dialog.dismiss();
        });
    }
}

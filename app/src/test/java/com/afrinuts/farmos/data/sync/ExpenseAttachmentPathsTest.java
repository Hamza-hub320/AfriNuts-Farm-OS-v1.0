package com.afrinuts.farmos.data.sync;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import org.junit.Test;

public class ExpenseAttachmentPathsTest {
    @Test public void storedPathIsNeverRenamed() {
        JsonObject ref=new JsonObject();ref.addProperty("path","farms/9/expense_attachments/e/previous-object.pdf");ref.addProperty("storageId","new-version");ref.addProperty("name","new.pdf");
        assertEquals("farms/9/expense_attachments/e/previous-object.pdf",ExpenseAttachmentPaths.forRef(9,"e",ref));
    }

    @Test public void storageIdUsesTheVersionedPath() {
        JsonObject ref=new JsonObject();ref.addProperty("storageId","version-1");ref.addProperty("name","my receipt.pdf");
        assertEquals("farms/9/expense_attachments/e/version-1-my_receipt.pdf",ExpenseAttachmentPaths.forRef(9,"e",ref));
    }

    @Test public void legacyRefUsesOneStableNamePath() {
        JsonObject ref=new JsonObject();ref.addProperty("name","old-receipt.pdf");
        assertEquals("farms/9/expense_attachments/e/old-receipt.pdf",ExpenseAttachmentPaths.forRef(9,"e",ref));
    }
}

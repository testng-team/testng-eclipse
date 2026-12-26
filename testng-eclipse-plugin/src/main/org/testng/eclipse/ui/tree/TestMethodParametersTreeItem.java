package org.testng.eclipse.ui.tree;

import org.eclipse.swt.widgets.TreeItem;
import org.testng.eclipse.ui.RunInfo;

/**
 * A tree node representing the parameters of a test method.
 * 
 * @author Cedric Beust <cedric@beust.com>
 */
public class TestMethodParametersTreeItem extends BaseTestMethodTreeItem {

  public TestMethodParametersTreeItem(TreeItem parent, RunInfo runInfo) {
    super(parent, runInfo);
  }

  protected String getLabel() {
    String result = getRunInfo().getParametersDisplay();
    // strip only the outer pair; values may contain parentheses
    return result.substring(1, result.length() - 1);
  }

}


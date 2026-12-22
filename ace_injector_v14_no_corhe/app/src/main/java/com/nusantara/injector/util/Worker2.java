package com.nusantara.injector.util;

import android.content.Context;
import android.os.AsyncTask;

public class Worker2 extends AsyncTask<Void, Integer, String> {

  private final WorkerAction workerAction;
  private final Context context;

  public Worker2(WorkerAction workerAction, Context context) {
    this.workerAction = workerAction;
    this.context = context;
  }

  @Override
  protected void onPreExecute() {
    super.onPreExecute();
  }

  @Override
  protected String doInBackground(Void... params) {
    if (workerAction != null) {
      workerAction.runFirst();
    }

    return null;
  }

  @Override
  protected void onProgressUpdate(Integer... values) {
    super.onProgressUpdate(values);
  }

  @Override
  protected void onPostExecute(String result) {
    super.onPostExecute(result);

    if (workerAction != null) {
      workerAction.runLast();
    }
  }
}
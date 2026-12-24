package vn.cockpit.keyhook;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Android gọi theo hẹn của Update: hỏi và tải bản mới. Vừa cài bản mới xong thì gọi phần xử lý phím dậy. */
public class UpdateJob extends JobService {
    @Override public boolean onStartJob(final JobParameters params) {
        KeyHook.wake(this);
        Update.check(getApplicationContext(), new Update.Done() {
            @Override public void done(boolean ok) { jobFinished(params, !ok); }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return true; // chưa xong mà bị dừng: lát nữa gọi lại
    }
}

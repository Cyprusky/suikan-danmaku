package me.svepisode.floatdm;
import android.service.notification.NotificationListenerService;
import android.content.*;
// Android supplies media session access only to enabled listeners or privileged apps.
// No notification callbacks are implemented. The service has no connection with UI content.
public final class SessionAccess extends NotificationListenerService {
 static ComponentName name(Context c){return new ComponentName(c,SessionAccess.class);}
 static boolean enabled(Context c){
  if(android.os.Build.VERSION.SDK_INT>=27)return c.getSystemService(android.app.NotificationManager.class).isNotificationListenerAccessGranted(name(c));
  String listeners=android.provider.Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
  if(listeners!=null)for(String v:listeners.split(":"))if(name(c).equals(ComponentName.unflattenFromString(v)))return true;
  return false;
 }
}

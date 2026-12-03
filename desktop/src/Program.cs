using System;
using System.IO;
using System.Reflection;
using System.Windows;
using System.Windows.Markup;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

namespace SwipeSortDesktop
{
    static class Program
    {
        [STAThread]
        static int Main()
        {
            var app = new Application();
            app.ShutdownMode = ShutdownMode.OnMainWindowClose;
            app.Resources = (ResourceDictionary)Xaml.Load("Theme.xaml");
            app.DispatcherUnhandledException += OnUnhandled;
            var main = new MainController();
            return app.Run(main.Window);
        }

        static void OnUnhandled(object sender, DispatcherUnhandledExceptionEventArgs e)
        {
            Log.Write("Unexpected error: " + e.Exception);
            MessageBox.Show(
                "Something went wrong:\n\n" + e.Exception.Message + "\n\nThe app keeps running. Details are in\n" + Log.FilePath,
                "SwipeSort", MessageBoxButton.OK, MessageBoxImage.Warning);
            e.Handled = true;
        }
    }

    /** Loads the .xaml screens that are embedded in the .exe. */
    static class Xaml
    {
        public static object Load(string name)
        {
            using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
            {
                if (s == null) throw new InvalidOperationException("Missing screen file " + name);
                return XamlReader.Load(s);
            }
        }

        public static BitmapFrame AppIcon()
        {
            try
            {
                using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("icon.png"))
                {
                    if (s == null) return null;
                    return BitmapFrame.Create(s, BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
                }
            }
            catch (Exception)
            {
                return null;
            }
        }
    }

    /** Small text log next to the app's saved data (for when something goes wrong). */
    static class Log
    {
        public static string FilePath
        {
            get { return Path.Combine(Store.DataDir, "log.txt"); }
        }

        public static void Write(string text)
        {
            try
            {
                var info = new FileInfo(FilePath);
                if (info.Exists && info.Length > 2000000) info.Delete();
                File.AppendAllText(FilePath, DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "  " + text + "\r\n");
            }
            catch (Exception)
            {
            }
        }
    }
}

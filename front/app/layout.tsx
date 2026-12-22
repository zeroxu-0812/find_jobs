"use client";

import "./globals.css";
import "./workspace.css";
import Sidebar from "./components/Sidebar";
import ContentArea from "./components/ContentArea";
import { ThemeProvider } from "next-themes";

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="zh-CN" suppressHydrationWarning>
      <head>
        <title>Find Jobs · 个人求职工作台</title>
        <meta name="description" content="专注 Boss 直聘的个人求职工作台，集中管理岗位筛选、AI 匹配、投递进度和求职记录。" />
        <link
          rel="icon"
          href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'%3E%3Crect width='100' height='100' rx='24' fill='%23182b26'/%3E%3Ctext x='24' y='76' font-family='Georgia,serif' font-size='80' font-weight='bold' fill='%23c7e4ba'%3Ef.%3C/text%3E%3C/svg%3E"
          type="image/svg+xml"
        />
      </head>
      <body suppressHydrationWarning className="dark:bg-blacksection">
        <ThemeProvider
          attribute="class"
          defaultTheme="light"
          enableSystem={false}
        >
          <div className="flex min-h-screen">
            <Sidebar />
            <ContentArea>
              {children}
            </ContentArea>
          </div>
        </ThemeProvider>
      </body>
    </html>
  );
}

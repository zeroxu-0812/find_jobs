package com.getjobs.worker.foreign;

import com.getjobs.application.entity.ForeignJobEntity;
import com.getjobs.application.entity.ForeignProfileEntity;
import com.getjobs.worker.manager.PlaywrightManager;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 外资岗位投递预填：在共享浏览器里打开 ATS 申请页，按档案填常见字段。
 * <p>
 * autoSubmit=false（默认）只预填、停在提交前，页面保持打开等用户检查后手动提交；
 * autoSubmit=true 才点击提交，并检测成功提示，检测不到就抛错让用户去浏览器确认，
 * 绝不假装投递成功。验证码和自定义问题（签证、薪资等下拉）无法可靠自动处理，
 * 始终需要人工过一遍——这也是默认不自动提交的原因。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForeignApplyService {

    private final PlaywrightManager playwrightManager;

    public record ApplyOutcome(boolean submitted, List<String> filledFields, List<String> warnings) {
    }

    public ApplyOutcome apply(ForeignJobEntity job, ForeignProfileEntity profile, boolean autoSubmit) {
        String url = job.getApplyUrl() != null && !job.getApplyUrl().isBlank()
                ? job.getApplyUrl() : job.getJobUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("该岗位没有申请链接，无法打开投递页");
        }
        // 浏览器不可用时 withForeignPage 抛清晰错误，调用方提示手动投递
        return playwrightManager.withForeignPage(url, page -> {
            List<String> filled = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            // ATS 申请表单多为前端渲染，等一小会儿让字段挂载
            page.waitForTimeout(1500);
            prefill(page, job, profile, filled, warnings);
            if (filled.isEmpty()) {
                throw new IllegalStateException(
                        "申请页已打开，但没有找到可预填的表单字段（页面结构可能已变化或需要先点 Apply），请在浏览器里手动填写");
            }
            if (!autoSubmit) {
                return new ApplyOutcome(false, filled, warnings);
            }
            submit(page, job.getProvider());
            return new ApplyOutcome(true, filled, warnings);
        });
    }

    private void prefill(Page page, ForeignJobEntity job, ForeignProfileEntity profile,
                         List<String> filled, List<String> warnings) {
        String fullName = nullToEmpty(profile.getFullName());
        String firstName = fullName.contains(" ")
                ? fullName.substring(0, fullName.indexOf(' ')) : fullName;
        String lastName = fullName.contains(" ")
                ? fullName.substring(fullName.indexOf(' ') + 1).strip() : "";

        // Greenhouse 拆 first/last，Lever/Ashby 是单个 name 字段，两边都试
        fill(page, "first name", firstName, filled,
                List.of("#first_name", "input[name='job_application[first_name]']"),
                List.of("first name"));
        fill(page, "last name", lastName, filled,
                List.of("#last_name", "input[name='job_application[last_name]']"),
                List.of("last name"));
        if (!filled.contains("first name")) {
            fill(page, "full name", fullName, filled,
                    List.of("input[name='name']", "#name", "input[name='_systemfield_name']",
                            "input[autocomplete='name']"),
                    List.of("full name", "your name", "name"));
        }
        fill(page, "email", profile.getEmail(), filled,
                List.of("#email", "input[name='email']", "input[type='email']",
                        "input[name='_systemfield_email']"),
                List.of("email"));
        fill(page, "phone", profile.getPhone(), filled,
                List.of("#phone", "input[name='phone']", "input[type='tel']"),
                List.of("phone"));
        fill(page, "linkedin", profile.getLinkedin(), filled,
                List.of("input[name='urls[LinkedIn]']", "input[name*='linkedin' i]",
                        "input[id*='linkedin' i]"),
                List.of("linkedin"));
        fill(page, "github", profile.getGithub(), filled,
                List.of("input[name='urls[GitHub]']", "input[name*='github' i]",
                        "input[id*='github' i]"),
                List.of("github"));
        fill(page, "location", profile.getLocation(), filled,
                List.of("input[name='location']", "input[id*='location' i]"),
                List.of("current location", "where are you located", "location"));
        fill(page, "work authorization", profile.getWorkAuthorization(), filled,
                List.of(), List.of("work authorization", "authorized to work", "sponsorship"));
        fill(page, "notice period", profile.getNoticePeriod(), filled,
                List.of(), List.of("notice period", "start date", "when can you start"));
        fill(page, "salary expectation", profile.getSalaryExpectation(), filled,
                List.of(), List.of("salary expectation", "expected salary", "compensation expectation"));
        fill(page, "cover letter", job.getCoverLetter(), filled,
                List.of("#cover_letter", "#cover_letter_text", "textarea[name='cover_letter']",
                        "textarea[name='comments']", "textarea[id*='cover' i]"),
                List.of("cover letter", "additional information", "anything else"));
        uploadResume(page, profile, filled, warnings);
    }

    private void uploadResume(Page page, ForeignProfileEntity profile,
                              List<String> filled, List<String> warnings) {
        String resumePath = profile.getResumePath();
        if (resumePath == null || resumePath.isBlank()) {
            warnings.add("档案里没有填简历文件路径，简历需要手动上传");
            return;
        }
        Path path = Paths.get(resumePath.strip());
        if (!Files.isRegularFile(path)) {
            warnings.add("简历文件不存在: " + resumePath + "，请手动上传");
            return;
        }
        List<String> selectors = List.of(
                "input[type='file'][name='resume']",
                "input[type='file'][id*='resume' i]",
                "input[type='file'][name='_systemfield_resume']",
                "input[type='file']");
        for (String selector : selectors) {
            try {
                Locator input = page.locator(selector).first();
                if (input.count() > 0) {
                    input.setInputFiles(path);
                    filled.add("resume");
                    return;
                }
            } catch (Exception e) {
                log.debug("简历上传选择器 {} 失败: {}", selector, e.getMessage());
            }
        }
        warnings.add("没找到简历上传控件，请手动上传简历");
    }

    /**
     * 先按已知选择器填，填不到再按 label/placeholder/name 关键词在 DOM 里找。
     * 只填空字段，不覆盖用户已经手动填好的内容。
     */
    private void fill(Page page, String field, String value, List<String> filled,
                      List<String> selectors, List<String> labelKeywords) {
        if (value == null || value.isBlank() || filled.contains(field)) {
            return;
        }
        for (String selector : selectors) {
            try {
                Locator input = page.locator(selector).first();
                if (input.count() == 0) {
                    continue;
                }
                String existing = input.inputValue(new Locator.InputValueOptions().setTimeout(1000));
                if (existing != null && !existing.isBlank()) {
                    filled.add(field);
                    return;
                }
                input.fill(value, new Locator.FillOptions().setTimeout(2000));
                filled.add(field);
                return;
            } catch (Exception e) {
                log.debug("字段 {} 选择器 {} 预填失败: {}", field, selector, e.getMessage());
            }
        }
        if (labelKeywords.isEmpty()) {
            return;
        }
        try {
            Object done = page.evaluate("""
                    ([keywords, value]) => {
                      const visible = el => el && el.offsetParent !== null && !el.disabled && !el.readOnly;
                      const setValue = (el) => {
                        if (el.value && el.value.trim()) return true;
                        const proto = el.tagName === 'TEXTAREA'
                          ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                        const setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
                        setter.call(el, value);
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        return true;
                      };
                      const fields = [...document.querySelectorAll('input, textarea')]
                        .filter(el => visible(el) && !['hidden','file','checkbox','radio','submit'].includes(el.type));
                      for (const keyword of keywords) {
                        for (const el of fields) {
                          const label = el.id
                            ? (document.querySelector(`label[for="${el.id}"]`)?.textContent || '') : '';
                          const wrapLabel = el.closest('label')?.textContent || '';
                          const haystack = [label, wrapLabel, el.placeholder || '', el.name || '',
                            el.id || '', el.getAttribute('aria-label') || ''].join(' ').toLowerCase();
                          if (haystack.includes(keyword)) return setValue(el);
                        }
                      }
                      return false;
                    }""", List.of(labelKeywords, value));
            if (Boolean.TRUE.equals(done)) {
                filled.add(field);
            }
        } catch (Exception e) {
            log.debug("字段 {} 按 label 预填失败: {}", field, e.getMessage());
        }
    }

    private void submit(Page page, String provider) {
        List<String> selectors = switch (provider == null ? "" : provider) {
            case "greenhouse" -> List.of("#submit_app", "button[type='submit']",
                    "input[type='submit']", "button:has-text('Submit Application')");
            case "lever" -> List.of(".template-btn-submit", "button[type='submit']",
                    "button:has-text('Submit application')");
            case "ashby" -> List.of("button:has-text('Submit Application')",
                    "button[type='submit']");
            default -> List.of("button[type='submit']", "input[type='submit']");
        };
        for (String selector : selectors) {
            try {
                Locator button = page.locator(selector).first();
                if (button.count() == 0) {
                    continue;
                }
                button.scrollIntoViewIfNeeded(new Locator.ScrollIntoViewIfNeededOptions().setTimeout(2000));
                button.click(new Locator.ClickOptions().setTimeout(5000));
                page.waitForTimeout(4000);
                String body = page.locator("body").innerText(
                        new Locator.InnerTextOptions().setTimeout(3000)).toLowerCase();
                if (body.contains("thank") || body.contains("application submitted")
                        || body.contains("application received") || body.contains("successfully")) {
                    return;
                }
                throw new IllegalStateException(
                        "已点击提交，但没检测到成功提示（可能有必填项/验证码未完成），请在浏览器里确认是否投递成功");
            } catch (IllegalStateException e) {
                throw e;
            } catch (Exception e) {
                log.debug("提交按钮选择器 {} 失败: {}", selector, e.getMessage());
            }
        }
        throw new IllegalStateException("没找到提交按钮，表单已预填，请在浏览器里手动提交");
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text.strip();
    }
}

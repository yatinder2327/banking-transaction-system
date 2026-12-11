
/**
 * auth.js - logic for login.html and signup.html.
 * Handles the show/hide password button, submits the login/signup forms
 * through the API and redirects the user based on their role.
 */
document.addEventListener("DOMContentLoaded", function () {

    // Eye icon button: toggles the password field between hidden and visible text
    document.querySelectorAll(".password-toggle").forEach(function (button) {
        button.addEventListener("click", function () {
            const input = document.getElementById(button.dataset.target);
            if (!input) return;
            const isHidden = input.type === "password";
            input.type = isHidden ? "text" : "password";
            button.setAttribute("aria-label", isHidden ? "Hide password" : "Show password");
            const icon = button.querySelector("i");
            if (icon) {
                icon.className = isHidden ? "fa-regular fa-eye-slash" : "fa-regular fa-eye";
            }
        });
    });

    const loginForm = document.getElementById("login-form");
    const signupForm = document.getElementById("signup-form");

    const messageBox = document.getElementById("auth-message");

    // Shows a success/error message box above the form
    function showMessage(message, type) {

        messageBox.textContent = message;

        messageBox.className = `alert alert-${type}`;

        messageBox.hidden = false;
    }

    // Converts form fields into a plain object, e.g. {email: "...", password: "..."}
    function getPayload(form) {

        return Object.fromEntries(
            new FormData(form).entries()
        );
    }

    // LOGIN
    if (loginForm) {

        loginForm.addEventListener("submit", async function (event) {

            event.preventDefault();

            const button = document.getElementById("login-button");

            button.disabled = true;
            button.textContent = "Signing in...";

            try {

                const result = await Api.post(
                    API_CONFIG.endpoints.auth.login,
                    getPayload(loginForm)
                );

                showMessage("Login successful!", "success");

                // Redirect by role: ADMIN -> admin dashboard, CUSTOMER -> customer portal
                if (result.role === "ADMIN") {

                    window.location.replace("/index.html");

                } else {

                    window.location.replace("/customer-home.html");

                }

            } catch (error) {

                showMessage(error.message, "danger");

            } finally {

                button.disabled = false;
                button.textContent = "Sign In";

            }

        });

    }

    // SIGNUP
    if (signupForm) {

        const passwordInput = document.getElementById("signup-password");
        const confirmInput = document.getElementById("signup-confirm-password");
        const confirmFeedback = document.getElementById("confirm-password-feedback");

        // Returns true when both password fields match; also toggles the inline error
        function checkPasswordsMatch() {
            const matches = passwordInput.value === confirmInput.value;
            const showError = !matches && confirmInput.value.length > 0;
            confirmInput.classList.toggle("is-invalid", showError);
            confirmFeedback.classList.toggle("d-block", showError);
            return matches;
        }

        // Live feedback while the user types in either field
        passwordInput.addEventListener("input", checkPasswordsMatch);
        confirmInput.addEventListener("input", checkPasswordsMatch);

        signupForm.addEventListener("submit", async function (event) {

            event.preventDefault();

            if (!checkPasswordsMatch()) {
                showMessage("Password and Confirm Password do not match.", "danger");
                confirmInput.focus();
                return;
            }

            messageBox.hidden = true;

            const button = document.getElementById("signup-button");

            button.disabled = true;
            button.textContent = "Creating account...";

            try {

                await Api.post(
                    API_CONFIG.endpoints.auth.signup,
                    getPayload(signupForm)
                );

                showMessage(
                    "Registration successful! Please login.",
                    "success"
                );

                signupForm.reset();

                // Give the user a moment to read the success message, then go to login
                setTimeout(function () {

                    window.location.href = "/login.html";

                }, 1200);

            } catch (error) {

                showMessage(error.message, "danger");

            } finally {

                button.disabled = false;
                button.textContent = "Create Account";

            }

        });

    }

});
